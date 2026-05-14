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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(ExpenseFlowService.class);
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
        Map<String, Object> workflowSlots = buildWorkflowSlots(caze, slotValues, content);
        Map<String, String> slotErrors = validateSlotValues(slotValues);
        boolean shouldResumeGraph = "WAITING_USER_INPUT".equalsIgnoreCase(caze.getStatus());
        applySlotsToCase(caze, workflowSlots);
        caze.setLastUserContent(trim(content, 2000));
        caze.setStatus(shouldResumeGraph ? "WAITING_USER_INPUT" : "RUNNING");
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
                    workflowSlots,
                    caze.getCurrentStep(),
                    isUserValidated(caze),
                    Boolean.TRUE.equals(caze.getInvoiceProvided()),
                    "DONE".equalsIgnoreCase(caze.getStatus()),
                    shouldResumeGraph
            ));
        } catch (Exception ex) {
            log.error("[ExpenseFlow] LangGraph4j 报账图执行失败 caseId={} conversationId={} userId={}",
                    caze.getCaseId(), caze.getConversationId(), caze.getUserId(), ex);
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
        applySlotsToCase(caze, graphSlotValues);
        caze.setInvoiceProvided(graphResult.invoiceParsed());
        caze.setAmountConfirmed(Boolean.TRUE.equals(toBoolean(graphSlotValues.get("amountConfirmed"))));
        caze.setCurrentStep(trimToNull(graphResult.currentStep(), 64));
        caze.setWorkflowPayloadJson(writeJson(Map.of(
                "promptPayload", graphResult.promptPayload(),
                "slotValues", graphSlotValues,
                "toolTrace", graphResult.toolTrace()
        )));

        if (graphResult.waitingUserInput()) {
            caze.setStatus("WAITING_USER_INPUT");
            caseRepo.save(caze);
            steps.add(ReAct.observation("EXPENSE", "LangGraph4j 触发 interrupt，等待用户补参后 resume", Map.of(
                    "requiredSlots", graphResult.missingFields(),
                    "resumed", graphResult.resumed()
            )));
            return ExpenseResult.waitUser(
                    firstNonBlank(graphResult.promptMessage(), buildWaitMessage(graphResult.missingFields(), slotErrors)),
                    graphResult.missingFields(),
                    buildGraphPromptPayload(graphResult, slotErrors, caze.getCaseId())
            );
        }

        int stepNo = (int) stepRepo.countByCaseId(caze.getCaseId());
        for (Map<String, Object> trace : graphResult.toolTrace()) {
            String tool = toTrimmedText(trace.get("tool"));
            String requestJson = toTrimmedText(trace.get("requestJson"));
            String responseText = toTrimmedText(trace.get("responseText"));
            saveToolCall(runId, tool, requestJson, responseText, true);
            saveExpenseStep(caze.getCaseId(), ++stepNo, tool.toUpperCase(), responseText);
            steps.add(ReAct.observation("EXPENSE", "LangGraph4j 节点 execute_invoice_parse 执行完成", Map.of(
                    "tool", tool,
                    "toolResult", trim(responseText, 400)
            )));
        }

        caze.setStatus(graphResult.terminated() ? "CLOSED" : (graphResult.expenseCreated() ? "DONE" : "RUNNING"));
        caze.setUpdatedAt(Instant.now());
        caseRepo.save(caze);

        if (graphResult.terminated()) {
            return new ExpenseResult(graphResult.finalMessage(), List.of(), List.of(), false, null);
        }

        return new ExpenseResult(
                graphResult.finalMessage(),
                List.of(new AgentAction(AgentActionType.START_EXPENSE_FLOW, Map.of(
                        "status", "DONE",
                        "caseId", caze.getCaseId(),
                        "expenseType", caze.getExpenseType(),
                        "amount", caze.getClaimedAmount() == null ? "" : caze.getClaimedAmount().toPlainString()
                ))),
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
            } catch (Exception ex) {
                log.debug("[ExpenseFlow] 从文本正则结果解析金额失败 text={} amount={}", trim(text, 200), m.group(1), ex);
                return null;
            }
        }
        // 容错：用户可能只写一个数字
        try {
            String t = text.trim();
            if (t.matches("^[0-9]+(?:\\.[0-9]{1,2})?$")) {
                return new BigDecimal(t);
            }
        } catch (Exception ex) {
            log.debug("[ExpenseFlow] 从纯数字文本解析金额失败 text={}", trim(text, 200), ex);
        }
        return null;
    }

    private static boolean isUserValidated(ExpenseCaseEntity caze) {
        if (caze == null) {
            return false;
        }
        String currentStep = caze.getCurrentStep();
        if (currentStep == null || currentStep.isBlank()) {
            return hasText(caze.getCompanyCode())
                    || hasText(caze.getCostCenter())
                    || hasText(caze.getProfitCenter())
                    || hasText(caze.getSelectedImageId())
                    || hasText(caze.getImageInfo())
                    || caze.getClaimedAmount() != null;
        }
        return !List.of(
                "START",
                "CHOOSE_EXPENSE_TYPE",
                "VALIDATE_USER",
                "USER_VALIDATE_FAILED"
        ).contains(currentStep.trim().toUpperCase());
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isBlank();
    }

    private Map<String, Object> buildWorkflowSlots(ExpenseCaseEntity caze, Map<String, Object> inputSlots, String content) {
        Map<String, Object> slots = new LinkedHashMap<>();
        putIfText(slots, "expenseType", firstNonBlank(toTrimmedText(inputSlots.get("expenseType")), toTrimmedText(inputSlots.get("selectedExpenseType")), caze.getExpenseType()));
        putIfText(slots, "detectedExpenseType", detectExpenseType(content));
        putIfText(slots, "expenseTypeName", caze.getExpenseTypeName());
        putIfText(slots, "companyCode", firstNonBlank(toTrimmedText(inputSlots.get("companyCode")), caze.getCompanyCode()));
        putIfText(slots, "companyName", caze.getCompanyName());
        putIfText(slots, "costCenter", firstNonBlank(toTrimmedText(inputSlots.get("costCenter")), caze.getCostCenter()));
        putIfText(slots, "costCenterName", caze.getCostCenterName());
        putIfText(slots, "profitCenter", firstNonBlank(toTrimmedText(inputSlots.get("profitCenter")), caze.getProfitCenter()));
        putIfText(slots, "profitCenterName", caze.getProfitCenterName());
        putIfText(slots, "selectedImageId", firstNonBlank(toTrimmedText(inputSlots.get("selectedImageId")), caze.getSelectedImageId()));
        putIfText(slots, "applicationId", firstNonBlank(toTrimmedText(inputSlots.get("applicationId")), caze.getApplicationId()));
        putIfText(slots, "imageInfo", extractImageInfo(inputSlots, content, caze.getImageInfo()));
        putIfText(slots, "expenseContent", extractExpenseContent(inputSlots, content, caze.getExpenseContent()));
        BigDecimal amount = extractAmount(inputSlots, content);
        if (amount == null) {
            amount = caze.getClaimedAmount();
        }
        if (amount != null) {
            slots.put("amount", amount.toPlainString());
        }
        Object confirmed = firstPresent(inputSlots.get("amountConfirmed"), inputSlots.get("confirmAmount"), caze.getAmountConfirmed());
        if (confirmed != null) {
            slots.put("amountConfirmed", confirmed);
        }
        return slots;
    }

    private void applySlotsToCase(ExpenseCaseEntity caze, Map<String, Object> slots) {
        caze.setExpenseType(trimToNull(toTrimmedText(slots.get("expenseType")), 64));
        caze.setExpenseTypeName(trimToNull(toTrimmedText(slots.get("expenseTypeName")), 128));
        caze.setCompanyCode(trimToNull(toTrimmedText(slots.get("companyCode")), 64));
        caze.setCompanyName(trimToNull(toTrimmedText(slots.get("companyName")), 128));
        caze.setCostCenter(trimToNull(toTrimmedText(slots.get("costCenter")), 128));
        caze.setCostCenterName(trimToNull(toTrimmedText(slots.get("costCenterName")), 128));
        caze.setProfitCenter(trimToNull(toTrimmedText(slots.get("profitCenter")), 128));
        caze.setProfitCenterName(trimToNull(toTrimmedText(slots.get("profitCenterName")), 128));
        caze.setSelectedImageId(trimToNull(toTrimmedText(slots.get("selectedImageId")), 128));
        caze.setApplicationId(trimToNull(toTrimmedText(slots.get("applicationId")), 128));
        caze.setImageInfo(trimToNull(toTrimmedText(slots.get("imageInfo")), 4000));
        caze.setExpenseContent(trimToNull(toTrimmedText(slots.get("expenseContent")), 2000));
        BigDecimal amount = extractAmount(slots, "");
        caze.setClaimedAmount(amount);
        caze.setAmountConfirmed(toBoolean(slots.get("amountConfirmed")));
    }

    private Map<String, Object> buildGraphPromptPayload(
            ExpenseLangGraphService.GraphRunResult graphResult,
            Map<String, String> slotErrors,
            String caseId
    ) {
        Map<String, Object> payload = new LinkedHashMap<>(graphResult.promptPayload());
        payload.put("mode", payload.getOrDefault("mode", "expense_interrupt_resume"));
        payload.put("requiredSlots", graphResult.missingFields());
        payload.put("slotErrors", slotErrors);
        payload.put("waitingUserInput", true);
        payload.put("resumeToken", caseId);
        payload.put("currentStep", graphResult.currentStep());
        payload.put("currentValues", graphResult.slotValues());
        return payload;
    }

    private static void putIfText(Map<String, Object> slots, String key, String value) {
        if (value != null && !value.isBlank()) {
            slots.put(key, value.trim());
        }
    }

    private static String detectExpenseType(String content) {
        if (content == null) {
            return "";
        }
        if (content.contains("入托")) {
            return "CHILDCARE";
        }
        if (content.contains("差旅") || content.contains("出差")) {
            return "TRAVEL";
        }
        if (content.contains("事前") || content.contains("申请单")) {
            return "PRE_APPLICATION";
        }
        if (content.contains("通讯") || content.contains("话费")) {
            return "COMMUNICATION";
        }
        return "";
    }

    private static Object firstPresent(Object... values) {
        if (values == null) {
            return null;
        }
        for (Object value : values) {
            if (value != null && !String.valueOf(value).isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static Boolean toBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value == null) {
            return false;
        }
        String text = String.valueOf(value).trim();
        return "true".equalsIgnoreCase(text) || "1".equals(text) || "确认".equals(text) || "yes".equalsIgnoreCase(text);
    }

    private BigDecimal extractAmount(Map<String, Object> slotValues, String text) {
        Object amountValue = slotValues.get("amount");
        if (amountValue != null && !String.valueOf(amountValue).isBlank()) {
            try {
                return new BigDecimal(String.valueOf(amountValue).trim());
            } catch (Exception ex) {
                log.warn("[ExpenseFlow] slot 金额格式不正确 amount={}", amountValue, ex);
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
            } catch (Exception ex) {
                log.warn("[ExpenseFlow] 校验金额格式失败 amount={}", amountValue, ex);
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
        } catch (Exception ex) {
            log.warn("[ExpenseFlow] JSON 序列化失败 valueType={}", o == null ? null : o.getClass().getName(), ex);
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
