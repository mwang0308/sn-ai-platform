package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.exec.AgentAction;
import org.sn.platform.ai.internal.dto.exec.AgentActionType;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.persistence.AgentToolCallLogEntity;
import org.sn.platform.ai.internal.persistence.AgentToolCallLogRepository;
import org.sn.platform.ai.internal.persistence.ExpenseCaseEntity;
import org.sn.platform.ai.internal.persistence.ExpenseCaseRepository;
import org.sn.platform.ai.internal.persistence.ExpenseCaseStepEntity;
import org.sn.platform.ai.internal.persistence.ExpenseCaseStepRepository;
import org.sn.platform.ai.internal.trace.ReAct;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报账流程（MVP 可跑通版，支持多轮）：
 * <p>
 * - 如果缺少必填槽位：返回 requiredSlots，并 stop（等待用户下一条消息）
 * - 如果槽位齐全：通过 MCP 依次执行发票解析、创建报销单两个工具步骤
 * <p>
 * 目的：展示 ReAct 的循环 + 跳出标识，以及业务流程通过独立 MCP 服务调用工具。
 */
@Service
public class ExpenseFlowService {

    private static final Pattern AMOUNT_PATTERN = Pattern.compile("(?:金额|amt|amount)\\s*[:：]?\\s*([0-9]+(?:\\.[0-9]{1,2})?)");

    private final ExpenseCaseRepository caseRepo;
    private final ExpenseCaseStepRepository stepRepo;
    private final AgentToolCallLogRepository toolCallLogRepo;
    private final ObjectMapper objectMapper;
    private final McpToolExecutorService mcpToolExecutorService;

    public ExpenseFlowService(
            ExpenseCaseRepository caseRepo,
            ExpenseCaseStepRepository stepRepo,
            AgentToolCallLogRepository toolCallLogRepo,
            ObjectMapper objectMapper,
            McpToolExecutorService mcpToolExecutorService
    ) {
        this.caseRepo = caseRepo;
        this.stepRepo = stepRepo;
        this.toolCallLogRepo = toolCallLogRepo;
        this.objectMapper = objectMapper;
        this.mcpToolExecutorService = mcpToolExecutorService;
    }

    public Optional<ExpenseCaseEntity> findActiveCase(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        return caseRepo.findTop1BySessionIdOrderByUpdatedAtDesc(sessionId.trim())
                .filter(c -> !"DONE".equalsIgnoreCase(c.getStatus()) && !"CLOSED".equalsIgnoreCase(c.getStatus()));
    }

    @Transactional
    public ExpenseResult continueFlow(String runId, ChatInput input, List<AgentStepLogDto> steps, int maxSteps) {
        String sessionId = input == null ? null : input.sessionId();
        String userId = input == null ? null : input.userId();
        if (sessionId == null || sessionId.isBlank()) {
            return ExpenseResult.waitUser("缺少 sessionId，无法推进报账流程。", List.of("sessionId"));
        }

        ExpenseCaseEntity caze = caseRepo.findTop1BySessionIdOrderByUpdatedAtDesc(sessionId.trim()).orElseGet(() -> {
            ExpenseCaseEntity c = new ExpenseCaseEntity();
            c.setCaseId("case-" + UUID.randomUUID().toString().substring(0, 8));
            c.setSessionId(sessionId.trim());
            c.setUserId(userId);
            c.setStatus("COLLECTING");
            c.setCreatedAt(Instant.now());
            c.setUpdatedAt(Instant.now());
            return c;
        });
        caze.setUpdatedAt(Instant.now());
        caseRepo.save(caze);

        // 解析用户输入补槽位（MVP：从自然语言中简单抽取金额；“发票”用是否出现关键字来判断）
        String content = input.content() == null ? "" : input.content().trim();
        boolean hasInvoiceHint = content.contains("发票") || content.toLowerCase().contains("invoice");
        BigDecimal amount = extractAmount(content);

        // 读取已有步骤，决定下一步（多轮：parse -> create）
        long existingSteps = stepRepo.countByCaseId(caze.getCaseId());
        boolean alreadyParsed = existingSteps >= 1;
        boolean alreadyCreated = existingSteps >= 2;

        List<String> required = new ArrayList<>();
        if (!hasInvoiceHint) required.add("invoice");
        if (amount == null) required.add("amount");

        if (!required.isEmpty()) {
            steps.add(ReAct.observation("EXPENSE", "缺少必填信息，暂停推进，等待用户补齐", Map.of(
                    "requiredSlots", required
            )));
            return ExpenseResult.waitUser("为继续报销流程，请补齐信息：" + String.join(", ", required), required);
        }

        // ReAct 多轮推进：同一次调用里，最多做 maxSteps 次“计划 -> 工具调用 -> 观察”。
        String stopReason = null;
        for (int iteration = 1; iteration <= maxSteps; iteration++) {
            boolean shouldContinue = true;
            steps.add(ReAct.thought("EXPENSE", "第 " + iteration + " 轮：选择下一步工具调用以推进状态机", ReAct.loop(iteration, maxSteps, true, null)));

            if (!alreadyParsed) {
                steps.add(ReAct.action("EXPENSE", "通过 MCP 调用工具：expense_invoice_parse", Map.of(
                        "caseId", caze.getCaseId()
                )));
                Map<String, Object> toolReq = Map.of(
                        "caseId", caze.getCaseId(),
                        "sessionId", caze.getSessionId(),
                        "userId", caze.getUserId(),
                        "hint", "invoice",
                        "content", content,
                        "amountHint", amount.toPlainString()
                );
                McpToolExecutorService.ToolExecutionResult toolResult;
                try {
                    toolResult = mcpToolExecutorService.execute("expense_invoice_parse", toolReq);
                } catch (Exception ex) {
                    saveToolCall(runId, "expense_invoice_parse", toolReq, Map.of("error", ex.getMessage()), false);
                    steps.add(ReAct.observation("EXPENSE", "通过 MCP 调用发票解析工具失败", Map.of(
                            "tool", "expense_invoice_parse",
                            "error", ex.getMessage()
                    )));
                    return new ExpenseResult(
                            "调用 MCP 发票解析工具失败，请稍后重试。",
                            List.of(),
                            List.of(),
                            true,
                            "请检查 mcp-service 是否正常运行。"
                    );
                }
                saveToolCall(runId, toolResult.displayToolName(), toolReq, toolResult.responseText(), true);

                ExpenseCaseStepEntity step = new ExpenseCaseStepEntity();
                step.setCaseId(caze.getCaseId());
                step.setStepNo((int) existingSteps + 1);
                step.setStepName("PARSE_INVOICE");
                step.setStatus("DONE");
                step.setPayloadJson(toolResult.responseText());
                step.setCreatedAt(Instant.now());
                stepRepo.save(step);

                existingSteps++;
                alreadyParsed = true;
                steps.add(ReAct.observation("EXPENSE", "观察：发票解析完成（通过 MCP）", Map.of(
                        "tool", toolResult.displayToolName(),
                        "toolResult", trim(toolResult.responseText(), 400)
                )));
                // 继续下一轮做 create
                continue;
            }

            if (!alreadyCreated) {
                steps.add(ReAct.action("EXPENSE", "通过 MCP 调用工具：expense_create", Map.of(
                        "caseId", caze.getCaseId(),
                        "amount", amount.toPlainString()
                )));
                Map<String, Object> toolReq = Map.of(
                        "caseId", caze.getCaseId(),
                        "sessionId", caze.getSessionId(),
                        "userId", userId,
                        "amount", amount.toPlainString(),
                        "content", content
                );
                McpToolExecutorService.ToolExecutionResult toolResult;
                try {
                    toolResult = mcpToolExecutorService.execute("expense_create", toolReq);
                } catch (Exception ex) {
                    saveToolCall(runId, "expense_create", toolReq, Map.of("error", ex.getMessage()), false);
                    steps.add(ReAct.observation("EXPENSE", "通过 MCP 调用报销单创建工具失败", Map.of(
                            "tool", "expense_create",
                            "error", ex.getMessage()
                    )));
                    return new ExpenseResult(
                            "调用 MCP 报销单创建工具失败，请稍后重试。",
                            List.of(),
                            List.of(),
                            true,
                            "请检查 mcp-service 是否正常运行。"
                    );
                }
                saveToolCall(runId, toolResult.displayToolName(), toolReq, toolResult.responseText(), true);

                ExpenseCaseStepEntity step = new ExpenseCaseStepEntity();
                step.setCaseId(caze.getCaseId());
                step.setStepNo((int) existingSteps + 1);
                step.setStepName("CREATE_EXPENSE");
                step.setStatus("DONE");
                step.setPayloadJson(toolResult.responseText());
                step.setCreatedAt(Instant.now());
                stepRepo.save(step);

                existingSteps++;
                alreadyCreated = true;
                caze.setStatus("DONE");
                caze.setUpdatedAt(Instant.now());
                caseRepo.save(caze);

                steps.add(ReAct.observation("EXPENSE", "观察：报销单已通过 MCP 工具创建", Map.of(
                        "tool", toolResult.displayToolName(),
                        "toolResult", trim(toolResult.responseText(), 400)
                )));
                shouldContinue = false;
                stopReason = "expense_done";
            } else {
                shouldContinue = false;
                stopReason = "already_done";
            }

            steps.add(ReAct.observation("EXPENSE", "结束循环", ReAct.loop(iteration, maxSteps, shouldContinue, stopReason)));
            break;
        }

        if (!alreadyCreated) {
            steps.add(ReAct.observation("EXPENSE", "达到最大迭代次数仍未完成，停止推进", Map.of(
                    "maxSteps", maxSteps
            )));
            return ExpenseResult.waitUser("报销流程推进未完成（已达到 maxSteps），请继续发送信息或稍后重试。", List.of());
        }

        List<AgentAction> actions = List.of(new AgentAction(AgentActionType.START_EXPENSE_FLOW, Map.of("status", "DONE")));
        return new ExpenseResult(
                "报销流程已完成：已通过 MCP 工具提交报销单。",
                actions,
                List.of(),
                false,
                null
        );
    }

    private BigDecimal extractAmount(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = AMOUNT_PATTERN.matcher(text);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1));
            } catch (Exception ignored) {
                return null;
            }
        }
        // 容错：用户可能只写一个数字
        try {
            String t = text.trim();
            if (t.matches("^[0-9]+(?:\\.[0-9]{1,2})?$")) {
                return new BigDecimal(t);
            }
        } catch (Exception ignored) {
            // ignore
        }
        return null;
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }

    private void saveToolCall(String runId, String toolName, Object req, Object resp, boolean success) {
        if (runId == null || runId.isBlank()) {
            return;
        }
        AgentToolCallLogEntity e = new AgentToolCallLogEntity();
        e.setRunId(runId);
        e.setStepNo(null);
        e.setToolName(toolName);
        e.setRequestJson(writeJson(req));
        e.setResponseJson(writeJson(resp));
        e.setSuccess(success);
        e.setCreatedAt(Instant.now());
        toolCallLogRepo.save(e);
    }

    private String writeJson(Object o) {
        try {
            if (o instanceof String text) {
                String trimmed = text.trim();
                if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                    return trimmed;
                }
            }
            return objectMapper.writeValueAsString(o);
        } catch (Exception ignored) {
            return null;
        }
    }

    public record ExpenseResult(
            String message,
            List<AgentAction> actions,
            List<String> requiredSlots,
            boolean needHuman,
            String followUpSuggestion
    ) {
        public static ExpenseResult waitUser(String message, List<String> requiredSlots) {
            return new ExpenseResult(
                    message,
                    List.of(new AgentAction(AgentActionType.ASK_CLARIFYING_QUESTION, Map.of("requiredSlots", requiredSlots))),
                    requiredSlots,
                    false,
                    "请按提示补齐信息后继续。"
            );
        }
    }
}
