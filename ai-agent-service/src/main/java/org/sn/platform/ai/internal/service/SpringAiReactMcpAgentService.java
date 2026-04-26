package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.config.ReactAgentProperties;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.dto.react.ReactAgentExecuteRequest;
import org.sn.platform.ai.internal.dto.react.ReactAgentExecuteResponse;
import org.sn.platform.ai.internal.dto.react.ReactAgentToolCallDto;
import org.sn.platform.ai.internal.trace.ReAct;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 一个“自己实现”的最小 ReAct Agent：
 * 1. 用 Spring AI ChatClient 调 Ollama
 * 2. 用 Spring AI MCP Client 拿到远程工具
 * 3. 手写 Thought -> Action -> Observation 循环，而不是把控制权完全交给自动 tool calling
 */
@Service
public class SpringAiReactMcpAgentService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final Logger log = LoggerFactory.getLogger(SpringAiReactMcpAgentService.class);

    private final ChatClient chatClient;
    private final ToolCallbackProvider mcpToolCallbacks;
    private final ObjectMapper objectMapper;
    private final ReactAgentProperties props;

    public SpringAiReactMcpAgentService(
            ChatClient.Builder chatClientBuilder,
            @Qualifier("mcpToolCallbacks") ToolCallbackProvider mcpToolCallbacks,
            ObjectMapper objectMapper,
            ReactAgentProperties props
    ) {
        this.chatClient = chatClientBuilder.build();
        this.mcpToolCallbacks = mcpToolCallbacks;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    public ReactAgentExecuteResponse execute(ReactAgentExecuteRequest request) {
        String runId = "REACT-" + UUID.randomUUID();
        int maxSteps = normalizeMaxSteps(request.maxSteps());
        List<AgentStepLogDto> steps = new ArrayList<>();
        List<ReactAgentToolCallDto> toolCalls = new ArrayList<>();
        List<TraceTurn> trace = new ArrayList<>();
        List<ToolDescriptor> tools = listTools();
        log.info("[ReAct智能体] 开始执行 runId={} sessionId={} userId={} traceId={} maxSteps={} question={}",
                runId, request.sessionId(), request.userId(), request.traceId(), maxSteps, trim(request.question(), 200));
        log.info("[ReAct智能体] 工具装载完成 runId={} toolsCount={} availableTools={}",
                runId, tools.size(), toolNames(tools));

        steps.add(ReAct.thought("REACT", "初始化 Spring AI ReAct Agent，加载可用 MCP 工具", mapOf(
                "runId", runId,
                "toolsCount", tools.size(),
                "maxSteps", maxSteps
        )));

        for (int iteration = 1; iteration <= maxSteps; iteration++) {
            steps.add(ReAct.thought("REACT", "开始第 " + iteration + " 轮 ReAct 推理", ReAct.loop(iteration, maxSteps, true, null)));
            log.info("[ReAct智能体] 轮次开始 runId={} iteration={} maxSteps={} traceSize={} toolCallsSoFar={}",
                    runId, iteration, maxSteps, trace.size(), toolCalls.size());

            String modelPrompt = buildUserPrompt(request, trace);
            String systemPrompt = buildSystemPrompt(tools);
            steps.add(ReAct.action("LLM", "调用 Ollama 生成下一步 Thought/Action", mapOf(
                    "iteration", iteration,
                    "question", trim(request.question(), 240)
            )));
            log.info("[ReAct智能体] 模型调用提示词 runId={} iteration={} systemPrompt={}",
                    runId, iteration, trim(systemPrompt, 4000));
            log.info("[ReAct智能体] 模型调用提示词 runId={} iteration={} userPrompt={}",
                    runId, iteration, trim(modelPrompt, 4000));

            String raw;
            try {
                raw = callModelWithTimeout(systemPrompt, modelPrompt);
                log.info("[ReAct智能体] 模型返回 runId={} iteration={} raw={}",
                        runId, iteration, trim(raw, 500));
            } catch (Exception ex) {
                log.error("[ReAct智能体] 模型调用失败 runId={} iteration={} completed=false stopReason={} errorMessage={}",
                        runId, iteration, "ollama_call_failed", trim(ex.getMessage(), 300), ex);
                steps.add(ReAct.observation("LLM", "Ollama 调用失败", mapOf(
                        "error", ex.getClass().getSimpleName() + ": " + trim(ex.getMessage(), 300)
                )));
                return new ReactAgentExecuteResponse(
                        runId,
                        null,
                        "Ollama 调用失败：" + safeText(ex.getMessage(), "unknown error"),
                        false,
                        "ollama_call_failed",
                        iteration,
                        toolNames(tools),
                        List.copyOf(toolCalls),
                        List.copyOf(steps)
                );
            }

            ModelDecision decision;
            try {
                decision = parseDecision(raw);
            } catch (Exception ex) {
                log.error("[ReAct智能体] 模型输出解析失败 runId={} iteration={} completed=false stopReason={} raw={} errorMessage={}",
                        runId, iteration, "invalid_model_response", trim(raw, 500), trim(ex.getMessage(), 240), ex);
                steps.add(ReAct.observation("LLM", "模型输出不是合法 JSON，结束本次执行", mapOf(
                        "raw", trim(raw, 600),
                        "error", trim(ex.getMessage(), 240)
                )));
                return new ReactAgentExecuteResponse(
                        runId,
                        null,
                        "模型输出不是合法 JSON，无法继续执行。",
                        false,
                        "invalid_model_response",
                        iteration,
                        toolNames(tools),
                        List.copyOf(toolCalls),
                        List.copyOf(steps)
                );
            }

            if ("FINAL".equals(decision.type()) && isThoughtFallbackAnswer(decision)) {
                log.warn("[ReAct智能体] FINAL 缺少有效最终答案，触发补全 runId={} iteration={} raw={}",
                        runId, iteration, trim(raw, 500));
                steps.add(ReAct.action("LLM", "模型仅返回 FINAL 标记但缺少最终答案，触发一次补全调用", mapOf(
                        "iteration", iteration,
                        "raw", trim(raw, 400)
                )));
                try {
                    String repairSystemPrompt = buildFinalAnswerRepairSystemPrompt();
                    String repairUserPrompt = buildFinalAnswerRepairUserPrompt(request, trace, raw);
                    log.info("[ReAct智能体] 最终答案补全提示词 runId={} iteration={} systemPrompt={}",
                            runId, iteration, trim(repairSystemPrompt, 4000));
                    log.info("[ReAct智能体] 最终答案补全提示词 runId={} iteration={} userPrompt={}",
                            runId, iteration, trim(repairUserPrompt, 4000));
                    String repairedRaw = callModelWithTimeout(repairSystemPrompt, repairUserPrompt);
                    log.info("[ReAct智能体] 最终答案补全返回 runId={} iteration={} raw={}",
                            runId, iteration, trim(repairedRaw, 500));
                    ModelDecision repairedDecision = parseDecision(repairedRaw);
                    if ("FINAL".equals(repairedDecision.type()) && StringUtils.hasText(repairedDecision.finalAnswer())) {
                        decision = repairedDecision;
                        steps.add(ReAct.observation("LLM", "最终答案补全成功", mapOf(
                                "iteration", iteration,
                                "finalAnswer", trim(repairedDecision.finalAnswer(), 240)
                        )));
                    } else {
                        steps.add(ReAct.observation("LLM", "最终答案补全未得到有效结果，继续使用兜底答案", mapOf(
                                "iteration", iteration,
                                "raw", trim(repairedRaw, 400)
                        )));
                    }
                } catch (Exception repairEx) {
                    log.warn("[ReAct智能体] 最终答案补全失败 runId={} iteration={} errorMessage={}",
                            runId, iteration, trim(repairEx.getMessage(), 240), repairEx);
                    steps.add(ReAct.observation("LLM", "最终答案补全失败，继续使用兜底答案", mapOf(
                            "iteration", iteration,
                            "error", trim(repairEx.getMessage(), 240)
                    )));
                }
            }

            steps.add(ReAct.observation("LLM", "模型已给出下一步决策", mapOf(
                    "decisionType", decision.type(),
                    "thought", trim(decision.thought(), 240),
                    "tool", decision.tool()
            )));
            log.info("[ReAct智能体] 模型决策 runId={} iteration={} decisionType={} thought={} tool={} finalAnswer={}",
                    runId, iteration, decision.type(), trim(decision.thought(), 120), decision.tool(), trim(decision.finalAnswer(), 240));

            if ("FINAL".equals(decision.type())) {
                log.info("[ReAct智能体] 执行完成 runId={} iteration={} completed=true stopReason={} finalAnswer={} errorMessage={}",
                        runId, iteration, "final_answer", trim(decision.finalAnswer(), 300), null);
                steps.add(ReAct.observation("REACT", "模型给出最终答案，结束循环", ReAct.loop(iteration, maxSteps, false, "final_answer")));
                return new ReactAgentExecuteResponse(
                        runId,
                        safeText(decision.finalAnswer(), "模型未返回最终答案。"),
                        null,
                        true,
                        "final_answer",
                        iteration,
                        toolNames(tools),
                        List.copyOf(toolCalls),
                        List.copyOf(steps)
                );
            }

            ToolDescriptor tool = findTool(tools, decision.tool());
            if (tool == null) {
                log.warn("[ReAct智能体] 工具不存在 runId={} iteration={} requestedTool={} availableTools={} completed=false stopReason={} errorMessage={}",
                        runId, iteration, decision.tool(), toolNames(tools), "tool_not_found",
                        "模型请求了不存在的工具：" + safeText(decision.tool(), "unknown"));
                steps.add(ReAct.observation("MCP", "模型请求了不存在的工具，结束执行", mapOf(
                        "tool", decision.tool(),
                        "availableTools", toolNames(tools)
                )));
                return new ReactAgentExecuteResponse(
                        runId,
                        null,
                        "模型请求了不存在的工具：" + safeText(decision.tool(), "unknown"),
                        false,
                        "tool_not_found",
                        iteration,
                        toolNames(tools),
                        List.copyOf(toolCalls),
                        List.copyOf(steps)
                );
            }

            Map<String, Object> toolInput = decision.toolInput() == null ? Map.of() : decision.toolInput();
            String toolInputJson;
            String toolResult;
            try {
                toolInputJson = objectMapper.writeValueAsString(toolInput);
                log.info("[ReAct智能体] 工具调用开始 runId={} iteration={} tool={} qualifiedTool={} toolInput={}",
                        runId, iteration, tool.displayName(), tool.requestedName(), trim(toolInputJson, 300));
                steps.add(ReAct.action("MCP", "通过 MCP 调用工具：" + tool.displayName(), mapOf(
                        "tool", tool.displayName(),
                        "toolInput", toolInput
                )));
                toolResult = tool.callback().call(toolInputJson);
                log.info("[ReAct智能体] 工具调用完成 runId={} iteration={} tool={} toolResult={}",
                        runId, iteration, tool.displayName(), trim(toolResult, 300));
                toolCalls.add(new ReactAgentToolCallDto(tool.displayName(), toolInput, toolResult, Instant.now()));
                steps.add(ReAct.observation("MCP", "工具调用完成", mapOf(
                        "tool", tool.displayName(),
                        "toolResult", trim(toolResult, 400)
                )));
            } catch (Exception ex) {
                log.error("[ReAct智能体] 工具调用失败 runId={} iteration={} tool={} completed=false stopReason={} errorMessage={}",
                        runId, iteration, tool.displayName(), "mcp_tool_call_failed", trim(ex.getMessage(), 300), ex);
                steps.add(ReAct.observation("MCP", "工具调用失败", mapOf(
                        "tool", tool.displayName(),
                        "error", ex.getClass().getSimpleName() + ": " + trim(ex.getMessage(), 300)
                )));
                return new ReactAgentExecuteResponse(
                        runId,
                        null,
                        "MCP 工具调用失败：" + tool.displayName(),
                        false,
                        "mcp_tool_call_failed",
                        iteration,
                        toolNames(tools),
                        List.copyOf(toolCalls),
                        List.copyOf(steps)
                );
            }

            trace.add(new TraceTurn(
                    iteration,
                    safeText(decision.thought(), "模型未给出思路摘要。"),
                    tool.requestedName(),
                    toolInput,
                    safeText(toolResult, "")
            ));
            log.info("[ReAct智能体] 轮次结束 runId={} iteration={} observation={} toolCallsSoFar={} shouldContinue={}",
                    runId, iteration, trim(toolResult, 240), toolCalls.size(), iteration < maxSteps);
        }

        log.warn("[ReAct智能体] 执行结束但未完成 runId={} completed=false stopReason={} iterations={} finalAnswer={} errorMessage={}",
                runId, "max_steps_reached", maxSteps, null, "达到最大迭代次数，模型仍未给出最终答案。");
        steps.add(ReAct.observation("REACT", "达到最大迭代次数仍未完成，停止执行", ReAct.loop(maxSteps, maxSteps, false, "max_steps_reached")));
        return new ReactAgentExecuteResponse(
                runId,
                null,
                "达到最大迭代次数，模型仍未给出最终答案。",
                false,
                "max_steps_reached",
                maxSteps,
                toolNames(tools),
                List.copyOf(toolCalls),
                List.copyOf(steps)
        );
    }

    private String callModelWithTimeout(String systemPrompt, String modelPrompt)
            throws InterruptedException, ExecutionException, TimeoutException {
        int timeoutSeconds = Math.max(1, props == null ? 20 : props.getLlmTimeoutSeconds());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = executor.submit(() -> chatClient.prompt()
                    .system(systemPrompt)
                    .user(modelPrompt)
                    .call()
                    .content());
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        }
    }

    private int normalizeMaxSteps(Integer requestMaxSteps) {
        int configured = props == null ? 6 : props.getMaxSteps();
        int actual = requestMaxSteps == null ? configured : requestMaxSteps;
        return Math.max(1, Math.min(actual, 12));
    }

    private List<ToolDescriptor> listTools() {
        List<ToolDescriptor> tools = new ArrayList<>();
        for (ToolCallback callback : mcpToolCallbacks.getToolCallbacks()) {
            String name = callback.getToolDefinition().name();
            String shortName = shortToolName(name);
            tools.add(new ToolDescriptor(name, shortName, callback.getToolDefinition().description(),
                    callback.getToolDefinition().inputSchema(), callback));
        }
        return tools;
    }

    private static List<String> toolNames(List<ToolDescriptor> tools) {
        return tools.stream().map(ToolDescriptor::displayName).toList();
    }

    private static ToolDescriptor findTool(List<ToolDescriptor> tools, String requestedTool) {
        if (!StringUtils.hasText(requestedTool)) {
            return null;
        }
        String normalized = requestedTool.trim().toLowerCase(Locale.ROOT);
        for (ToolDescriptor tool : tools) {
            if (tool.qualifiedName().equalsIgnoreCase(normalized)
                    || tool.shortName().equalsIgnoreCase(normalized)
                    || tool.displayName().equalsIgnoreCase(normalized)) {
                return tool;
            }
        }
        return null;
    }

    private String buildSystemPrompt(List<ToolDescriptor> tools) {
        StringBuilder sb = new StringBuilder();
        sb.append("""
                你是一个使用 ReAct 模式工作的企业智能体。
                你每一轮只能输出一个 JSON 对象，不允许输出 Markdown，不允许输出额外解释。

                你的任务规则：
                1. 先分析用户问题和已有 Observation。
                2. 如果需要外部信息，就选择一个工具调用。
                3. 如果信息已经足够，就直接返回最终答案。
                4. thought 字段必须是简短中文摘要，不要泄露冗长推理。
                5. type 只能是 TOOL 或 FINAL。

                输出 JSON schema：
                {
                  "type": "TOOL|FINAL",
                  "thought": "一句中文摘要",
                  "tool": "当 type=TOOL 时填写工具名，否则可省略",
                  "toolInput": { "任意工具参数": "值" },
                  "finalAnswer": "当 type=FINAL 时填写最终答案"
                }

                重要约束：
                - 当 type=FINAL 时，必须返回 finalAnswer，不能省略。
                - 不要只返回 {"type":"FINAL","thought":"..."}，这会被视为格式不完整。
                - FINAL 示例：
                  {"type":"FINAL","thought":"已经拿到全部结果","finalAnswer":"当前时间是 2026-04-26 00:22:00，7+35=42。"}

                可用工具：
                """);
        for (ToolDescriptor tool : tools) {
            sb.append("- name=").append(tool.displayName())
                    .append("; description=").append(trim(tool.description(), 180))
                    .append("; inputSchema=").append(trim(tool.inputSchema(), 240))
                    .append('\n');
        }
        sb.append("""

                如果用户要求“现在几点”“当前时间”等，优先调用时间工具。
                如果用户要求计算，优先调用计算工具。
                如果用户只是让你回显某段文本，可以调用 echo 工具。
                """);
        return sb.toString();
    }

    private String buildUserPrompt(ReactAgentExecuteRequest request, List<TraceTurn> trace) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户问题：\n").append(request.question()).append("\n\n");
        if (StringUtils.hasText(request.sessionId())) {
            sb.append("sessionId=").append(request.sessionId()).append('\n');
        }
        if (StringUtils.hasText(request.userId())) {
            sb.append("userId=").append(request.userId()).append('\n');
        }
        if (StringUtils.hasText(request.traceId())) {
            sb.append("traceId=").append(request.traceId()).append('\n');
        }
        if (!trace.isEmpty()) {
            sb.append("\n已有 ReAct 轨迹：\n");
            for (TraceTurn turn : trace) {
                sb.append("第 ").append(turn.iteration()).append(" 轮\n");
                sb.append("Thought: ").append(turn.thought()).append('\n');
                sb.append("Action: ").append(turn.tool()).append(" ").append(turn.toolInput()).append('\n');
                sb.append("Observation: ").append(turn.observation()).append("\n\n");
            }
        }
        sb.append("现在请输出下一步 JSON 决策。");
        return sb.toString();
    }

    private String buildFinalAnswerRepairSystemPrompt() {
        return """
                你是一个 ReAct 智能体的最终答案补全器。
                你会收到用户问题、已有工具观察结果、以及上一轮模型的不完整 JSON。

                你的任务：
                - 只输出一个合法 JSON
                - type 必须是 FINAL
                - 必须提供 finalAnswer
                - thought 可以保留为一句简短中文摘要
                - 不要输出 Markdown，不要输出解释

                输出格式：
                {
                  "type": "FINAL",
                  "thought": "一句中文摘要",
                  "finalAnswer": "面向用户的完整最终答案"
                }
                """;
    }

    private String buildFinalAnswerRepairUserPrompt(ReactAgentExecuteRequest request, List<TraceTurn> trace, String raw) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户问题：\n").append(request.question()).append("\n\n");
        if (!trace.isEmpty()) {
            sb.append("已有工具观察结果：\n");
            for (TraceTurn turn : trace) {
                sb.append("第 ").append(turn.iteration()).append(" 轮\n");
                sb.append("Thought: ").append(turn.thought()).append('\n');
                sb.append("Action: ").append(turn.tool()).append(" ").append(turn.toolInput()).append('\n');
                sb.append("Observation: ").append(turn.observation()).append("\n\n");
            }
        }
        sb.append("上一轮模型返回了不完整 JSON：\n").append(raw).append("\n\n");
        sb.append("请基于已有观察结果，补全并返回 FINAL JSON，且 finalAnswer 必须是完整可读的最终答复。");
        return sb.toString();
    }

    private ModelDecision parseDecision(String raw) throws Exception {
        String normalized = stripMarkdown(raw);
        Map<String, Object> json = objectMapper.readValue(normalized, MAP_TYPE);
        String type = normalizeDecisionType((String) json.get("type"));
        String thought = asText(json.get("thought"));
        String tool = asText(json.get("tool"));
        String finalAnswer = firstNonBlank(
                asText(json.get("finalAnswer")),
                asText(json.get("answer")),
                asText(json.get("message")),
                asText(json.get("result"))
        );

        Map<String, Object> toolInput = null;
        Object toolInputValue = json.get("toolInput");
        if (toolInputValue instanceof Map<?, ?> mapValue) {
            toolInput = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : mapValue.entrySet()) {
                if (entry.getKey() != null) {
                    toolInput.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
        }

        if ("TOOL".equals(type) && !StringUtils.hasText(tool)) {
            throw new IllegalArgumentException("type=TOOL 但 tool 为空");
        }
        if ("FINAL".equals(type) && !StringUtils.hasText(finalAnswer)) {
            finalAnswer = thought;
        }
        if ("FINAL".equals(type) && !StringUtils.hasText(finalAnswer)) {
            throw new IllegalArgumentException("type=FINAL 但 finalAnswer 为空");
        }
        return new ModelDecision(type, thought, tool, toolInput, finalAnswer);
    }

    private static String normalizeDecisionType(String rawType) {
        if (!StringUtils.hasText(rawType)) {
            return "FINAL";
        }
        String value = rawType.trim().toUpperCase(Locale.ROOT);
        return switch (value) {
            case "TOOL", "ACTION" -> "TOOL";
            default -> "FINAL";
        };
    }

    private static String stripMarkdown(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "{}";
        }
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNewLine = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewLine >= 0 && lastFence > firstNewLine) {
                text = text.substring(firstNewLine + 1, lastFence).trim();
            }
        }
        return text;
    }

    private static String asText(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String shortToolName(String qualifiedName) {
        if (!StringUtils.hasText(qualifiedName)) {
            return "";
        }
        int idx = qualifiedName.lastIndexOf('_');
        if (idx >= 0 && idx + 1 < qualifiedName.length()) {
            return qualifiedName.substring(idx + 1);
        }
        return qualifiedName;
    }

    private static Map<String, Object> mapOf(Object... args) {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) {
            Object key = args[i];
            Object value = args[i + 1];
            if (key != null && value != null) {
                map.put(String.valueOf(key), value);
            }
        }
        return Map.copyOf(map);
    }

    private static String trim(String text, int maxLen) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }

    private static String safeText(String text, String fallback) {
        return StringUtils.hasText(text) ? text.trim() : fallback;
    }

    private static boolean isThoughtFallbackAnswer(ModelDecision decision) {
        if (decision == null || !"FINAL".equals(decision.type())) {
            return false;
        }
        if (!StringUtils.hasText(decision.finalAnswer())) {
            return true;
        }
        if (!StringUtils.hasText(decision.thought())) {
            return false;
        }
        return decision.finalAnswer().trim().equals(decision.thought().trim());
    }

    private static String firstNonBlank(String... values) {
        if (values == null || values.length == 0) {
            return null;
        }
        for (String value : values) {
            if (StringUtils.hasText(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private record ToolDescriptor(
            String qualifiedName,
            String shortName,
            String description,
            String inputSchema,
            ToolCallback callback
    ) {
        String displayName() {
            return shortName == null || shortName.isBlank() ? qualifiedName : shortName;
        }

        String requestedName() {
            return qualifiedName;
        }
    }

    private record TraceTurn(
            int iteration,
            String thought,
            String tool,
            Map<String, Object> toolInput,
            String observation
    ) {
    }

    private record ModelDecision(
            String type,
            String thought,
            String tool,
            Map<String, Object> toolInput,
            String finalAnswer
    ) {
    }
}
