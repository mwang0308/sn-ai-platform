package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
    private static final List<String> REQUIRED_EXPENSE_FIELDS = List.of("costCenter", "imageInfo", "amount", "expenseContent");

    private final ExpenseCaseRepository caseRepo;
    private final ExpenseCaseStepRepository stepRepo;
    private final AgentToolCallLogRepository toolCallLogRepo;
    private final ObjectMapper objectMapper;
    private final ExpenseLangGraphService expenseLangGraphService;

    public ExpenseFlowService(
            ExpenseCaseRepository caseRepo,
            ExpenseCaseStepRepository stepRepo,
            AgentToolCallLogRepository toolCallLogRepo,
            ObjectMapper objectMapper,
            ExpenseLangGraphService expenseLangGraphService
    ) {
        this.caseRepo = caseRepo;
        this.stepRepo = stepRepo;
        this.toolCallLogRepo = toolCallLogRepo;
        this.objectMapper = objectMapper;
        this.expenseLangGraphService = expenseLangGraphService;
    }

    public Optional<ExpenseCaseEntity> findActiveCase(String conversationId) {
        return findActiveCase(conversationId, null);
    }

    public Optional<ExpenseCaseEntity> findActiveCase(String conversationId, String userId) {
        if (conversationId == null || conversationId.isBlank()) {
            if (userId == null || userId.isBlank()) {
                return Optional.empty();
            }
            // 新会话进来但 userId 相同的场景，允许按用户兜底找到最近未完成的报账 case。
            return caseRepo.findTop1ByUserIdOrderByUpdatedAtDesc(userId.trim())
                    .filter(c -> !"DONE".equalsIgnoreCase(c.getStatus()) && !"CLOSED".equalsIgnoreCase(c.getStatus()));
        }
        Optional<ExpenseCaseEntity> bySession = caseRepo.findTop1ByConversationIdOrderByUpdatedAtDesc(conversationId.trim())
                .filter(c -> !"DONE".equalsIgnoreCase(c.getStatus()) && !"CLOSED".equalsIgnoreCase(c.getStatus()));
        if (bySession.isPresent()) {
            return bySession;
        }
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        return caseRepo.findTop1ByUserIdOrderByUpdatedAtDesc(userId.trim())
                .filter(c -> !"DONE".equalsIgnoreCase(c.getStatus()) && !"CLOSED".equalsIgnoreCase(c.getStatus()));
    }

    @Transactional
    public ExpenseResult continueFlow(String runId, ChatInput input, List<AgentStepLogDto> steps, int maxSteps) {
        String conversationId = input == null ? null : input.conversationId();
        String userId = input == null ? null : input.userId();
        if (conversationId == null || conversationId.isBlank()) {
            return ExpenseResult.waitUser("缺少 conversationId，无法推进报账流程。", List.of("conversationId"), Map.of(
                    "mode", "expense_interrupt_resume",
                    "requiredSlots", List.of("conversationId"),
                    "waitingUserInput", true,
                    "slotFields", List.of(Map.of(
                            "name", "conversationId",
                            "label", "会话 ID",
                            "inputType", "text",
                            "required", true,
                            "placeholder", "请重新建立会话后再提交"
                    ))
            ));
        }

        ExpenseCaseEntity caze = findActiveCase(conversationId, userId).orElseGet(() -> {
            ExpenseCaseEntity c = new ExpenseCaseEntity();
            c.setCaseId("case-" + UUID.randomUUID().toString().substring(0, 8));
            c.setConversationId(conversationId.trim());
            c.setUserId(userId);
            c.setStatus("COLLECTING");
            c.setCreatedAt(Instant.now());
            c.setUpdatedAt(Instant.now());
            return c;
        });
        // 一旦命中旧 case，就把它重新绑定到当前 conversationId，后续 websocket 消息都走新会话。
        caze.setConversationId(conversationId.trim());
        if (userId != null && !userId.isBlank()) {
            caze.setUserId(userId.trim());
        }
        caze.setUpdatedAt(Instant.now());

        String content = input.content() == null ? "" : input.content().trim();
        Map<String, Object> slotValues = input.slotValues() == null ? Map.of() : input.slotValues();
        String costCenter = firstNonBlank(toTrimmedText(slotValues.get("costCenter")), caze.getCostCenter());
        String imageInfo = extractImageInfo(slotValues, content, caze.getImageInfo());
        String expenseContent = extractExpenseContent(slotValues, content, caze.getExpenseContent());
        BigDecimal currentAmount = extractAmount(slotValues, content);
        BigDecimal amount = currentAmount != null ? currentAmount : caze.getClaimedAmount();
        Map<String, String> slotErrors = validateSlotValues(slotValues);

        // 读取已有步骤，决定下一步（多轮：parse -> create）
        long existingSteps = stepRepo.countByCaseId(caze.getCaseId());
        boolean alreadyParsed = existingSteps >= 1;
        boolean alreadyCreated = existingSteps >= 2;

        boolean imageProvided = !imageInfo.isBlank();
        boolean invoiceProvided = alreadyParsed || imageProvided || Boolean.TRUE.equals(caze.getInvoiceProvided());
        String mergedContent = firstNonBlank(expenseContent, safeText(caze.getLastUserContent()));
        boolean shouldResumeGraph = "WAITING_USER_INPUT".equalsIgnoreCase(caze.getStatus());

        caze.setInvoiceProvided(invoiceProvided);
        caze.setClaimedAmount(amount);
        caze.setCostCenter(trimToNull(costCenter, 128));
        caze.setImageInfo(trimToNull(imageInfo, 4000));
        caze.setExpenseContent(trimToNull(expenseContent, 2000));
        caze.setLastUserContent(trim(mergedContent, 2000));
        if (alreadyCreated) {
            caze.setStatus("DONE");
        } else if (alreadyParsed) {
            caze.setStatus("PARSED");
        } else {
            caze.setStatus("COLLECTING");
        }
        caseRepo.save(caze);
        steps.add(ReAct.action("EXPENSE", "通过 LangGraph4j 执行报账图（validate -> interrupt/resume -> MCP tools）", Map.of(
                "caseId", caze.getCaseId(),
                "resume", shouldResumeGraph
        )));

        ExpenseLangGraphService.GraphRunResult graphResult;
        try {
            graphResult = expenseLangGraphService.run(new ExpenseLangGraphService.ExpenseGraphRequest(
                    caze.getCaseId(),
                    caze.getConversationId(),
                    caze.getUserId(),
                    costCenter,
                    imageInfo,
                    amount,
                    mergedContent,
                    alreadyParsed,
                    alreadyCreated,
                    shouldResumeGraph
            ));
        } catch (Exception ex) {
            steps.add(ReAct.observation("EXPENSE", "LangGraph4j 报账图执行失败", Map.of(
                    "caseId", caze.getCaseId(),
                    "error", ex.getMessage()
            )));
            return new ExpenseResult(
                    "报账流程执行失败，请稍后重试。",
                    List.of(),
                    List.of(),
                    true,
                    "请检查 ai-agent-service / mcp-service 日志。"
            );
        }

        Map<String, Object> graphSlotValues = graphResult.slotValues();
        String finalCostCenter = toTrimmedText(graphSlotValues.get("costCenter"));
        String finalImageInfo = toTrimmedText(graphSlotValues.get("imageInfo"));
        String finalExpenseContent = toTrimmedText(graphSlotValues.get("expenseContent"));
        BigDecimal finalAmount = extractAmount(graphSlotValues, mergedContent);
        caze.setCostCenter(trimToNull(finalCostCenter, 128));
        caze.setImageInfo(trimToNull(finalImageInfo, 4000));
        caze.setExpenseContent(trimToNull(finalExpenseContent, 2000));
        caze.setClaimedAmount(finalAmount);
        caze.setInvoiceProvided(graphResult.invoiceParsed() || !finalImageInfo.isBlank());

        if (graphResult.waitingUserInput()) {
            caze.setStatus("WAITING_USER_INPUT");
            caseRepo.save(caze);
            steps.add(ReAct.observation("EXPENSE", "LangGraph4j 触发 interrupt，等待用户补参后 resume", Map.of(
                    "requiredSlots", graphResult.missingFields(),
                    "resumed", graphResult.resumed()
            )));
            return ExpenseResult.waitUser(
                    buildWaitMessage(graphResult.missingFields(), slotErrors),
                    graphResult.missingFields(),
                    buildSlotPromptPayload(graphResult.missingFields(), slotErrors, caze.getCaseId(), finalCostCenter, finalImageInfo, finalAmount, finalExpenseContent)
            );
        }

        int stepNo = (int) existingSteps;
        if (!alreadyParsed && !graphResult.parseToolResponse().isBlank()) {
            saveToolCall(runId, graphResult.parseToolName(), graphResult.parseToolRequest(), graphResult.parseToolResponse(), true);
            saveExpenseStep(caze.getCaseId(), ++stepNo, "PARSE_INVOICE", graphResult.parseToolResponse());
            steps.add(ReAct.observation("EXPENSE", "LangGraph4j 节点 execute_invoice_parse 执行完成", Map.of(
                    "tool", graphResult.parseToolName(),
                    "toolResult", trim(graphResult.parseToolResponse(), 400)
            )));
        }
        if (!alreadyCreated && !graphResult.createToolResponse().isBlank()) {
            saveToolCall(runId, graphResult.createToolName(), graphResult.createToolRequest(), graphResult.createToolResponse(), true);
            saveExpenseStep(caze.getCaseId(), ++stepNo, "CREATE_EXPENSE", graphResult.createToolResponse());
            steps.add(ReAct.observation("EXPENSE", "LangGraph4j 节点 execute_expense_create 执行完成", Map.of(
                    "tool", graphResult.createToolName(),
                    "toolResult", trim(graphResult.createToolResponse(), 400)
            )));
        }

        caze.setStatus(graphResult.expenseCreated() ? "DONE" : (graphResult.invoiceParsed() ? "PARSED" : "COLLECTING"));
        caze.setUpdatedAt(Instant.now());
        caseRepo.save(caze);

        if (!graphResult.expenseCreated()) {
            return ExpenseResult.waitUser("报销流程推进未完成，请继续发送信息。", List.of(), Map.of(
                    "mode", "expense_interrupt_resume",
                    "requiredSlots", List.of(),
                    "slotFields", List.of(),
                    "slotErrors", Map.of(),
                    "waitingUserInput", false
            ));
        }

        return new ExpenseResult(
                graphResult.finalMessage(),
                List.of(new AgentAction(AgentActionType.START_EXPENSE_FLOW, Map.of("status", "DONE"))),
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

    private BigDecimal extractAmount(Map<String, Object> slotValues, String text) {
        Object amountValue = slotValues.get("amount");
        if (amountValue != null && !String.valueOf(amountValue).isBlank()) {
            try {
                return new BigDecimal(String.valueOf(amountValue).trim());
            } catch (Exception ignored) {
                return null;
            }
        }
        return extractAmount(text);
    }

    private String extractImageInfo(Map<String, Object> slotValues, String content, String persistedValue) {
        String imageInfo = firstNonBlank(
                toTrimmedText(slotValues.get("imageInfo")),
                toTrimmedText(slotValues.get("invoice")),
                toTrimmedText(slotValues.get("content"))
        );
        if (!imageInfo.isBlank()) {
            return imageInfo;
        }
        if (content != null && (content.contains("发票") || content.contains("影像") || content.toLowerCase().contains("invoice"))) {
            return content.trim();
        }
        return safeText(persistedValue);
    }

    private String extractExpenseContent(Map<String, Object> slotValues, String content, String persistedValue) {
        return firstNonBlank(
                toTrimmedText(slotValues.get("expenseContent")),
                toTrimmedText(slotValues.get("reimbursementContent")),
                safeText(content),
                safeText(persistedValue)
        );
    }

    private Map<String, String> validateSlotValues(Map<String, Object> slotValues) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (slotValues == null || slotValues.isEmpty()) {
            return errors;
        }
        Object amountValue = slotValues.get("amount");
        if (amountValue != null && !String.valueOf(amountValue).isBlank()) {
            try {
                new BigDecimal(String.valueOf(amountValue).trim());
            } catch (Exception ignored) {
                errors.put("amount", "金额格式不正确，请输入数字，例如 128.50");
            }
        }
        Object costCenterValue = slotValues.get("costCenter");
        if (costCenterValue != null && String.valueOf(costCenterValue).isBlank()) {
            errors.put("costCenter", "请填写成本中心");
        }
        Object imageInfoValue = slotValues.containsKey("imageInfo") ? slotValues.get("imageInfo") : slotValues.get("invoice");
        if (imageInfoValue != null && String.valueOf(imageInfoValue).isBlank()) {
            errors.put("imageInfo", "请填写影像信息");
        }
        Object expenseContentValue = slotValues.get("expenseContent");
        if (expenseContentValue != null && String.valueOf(expenseContentValue).isBlank()) {
            errors.put("expenseContent", "请填写报账内容");
        }
        return errors;
    }

    private Map<String, Object> buildSlotPromptPayload(
            List<String> required,
            Map<String, String> slotErrors,
            String caseId,
            String costCenter,
            String imageInfo,
            BigDecimal amount,
            String expenseContent
    ) {
        List<Map<String, Object>> slotFields = new ArrayList<>();
        if (required.contains("costCenter") || slotErrors.containsKey("costCenter")) {
            slotFields.add(Map.of(
                    "name", "costCenter",
                    "label", "成本中心",
                    "inputType", "text",
                    "required", true,
                    "placeholder", "例如 CC1001 / 市场部"
            ));
        }
        if (required.contains("imageInfo") || slotErrors.containsKey("imageInfo")) {
            slotFields.add(Map.of(
                    "name", "imageInfo",
                    "label", "影像信息",
                    "inputType", "textarea",
                    "required", true,
                    "placeholder", "请输入影像 OCR、附件摘要、文件地址或凭证说明"
            ));
        }
        if (required.contains("amount") || slotErrors.containsKey("amount")) {
            slotFields.add(Map.of(
                    "name", "amount",
                    "label", "报销金额",
                    "inputType", "number",
                    "required", true,
                    "placeholder", "例如 128.50"
            ));
        }
        if (required.contains("expenseContent") || slotErrors.containsKey("expenseContent")) {
            slotFields.add(Map.of(
                    "name", "expenseContent",
                    "label", "报账内容",
                    "inputType", "textarea",
                    "required", true,
                    "placeholder", "请输入报账事由、用途或费用说明"
            ));
        }

        Map<String, Object> currentValues = new LinkedHashMap<>();
        currentValues.put("caseId", caseId);
        if (!costCenter.isBlank()) {
            currentValues.put("costCenter", costCenter);
        }
        if (!imageInfo.isBlank()) {
            currentValues.put("imageInfo", trim(imageInfo, 200));
        }
        if (amount != null) {
            currentValues.put("amount", amount.toPlainString());
        }
        if (!expenseContent.isBlank()) {
            currentValues.put("expenseContent", trim(expenseContent, 200));
        }

        return Map.of(
                "mode", "expense_interrupt_resume",
                "requiredSlots", required,
                "slotFields", slotFields,
                "slotErrors", slotErrors,
                "currentValues", currentValues,
                "waitingUserInput", true,
                "resumeToken", caseId
        );
    }

    private String buildWaitMessage(List<String> required, Map<String, String> slotErrors) {
        if (!slotErrors.isEmpty()) {
            return "你提交的表单里有待修正字段：" + String.join("；", slotErrors.values());
        }
        List<String> ordered = REQUIRED_EXPENSE_FIELDS.stream()
                .filter(required::contains)
                .toList();
        return "为继续报账流程，请补齐信息：" + String.join("、", ordered);
    }

    private static String toTrimmedText(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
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

    private static String safeText(String text) {
        return text == null ? "" : text.trim();
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    private static String trimToNull(String text, int maxLen) {
        String trimmed = trim(text, maxLen);
        if (trimmed == null || trimmed.isBlank()) {
            return null;
        }
        return trimmed;
    }

    private void saveExpenseStep(String caseId, int stepNo, String stepName, String payloadJson) {
        ExpenseCaseStepEntity step = new ExpenseCaseStepEntity();
        step.setCaseId(caseId);
        step.setStepNo(stepNo);
        step.setStepName(stepName);
        step.setStatus("DONE");
        step.setPayloadJson(payloadJson);
        step.setCreatedAt(Instant.now());
        stepRepo.save(step);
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
        public static ExpenseResult waitUser(String message, List<String> requiredSlots, Map<String, Object> promptPayload) {
            return new ExpenseResult(
                    message,
                    List.of(new AgentAction(AgentActionType.ASK_CLARIFYING_QUESTION, promptPayload)),
                    requiredSlots,
                    false,
                    "请按提示补齐信息后继续。"
            );
        }
    }
}
