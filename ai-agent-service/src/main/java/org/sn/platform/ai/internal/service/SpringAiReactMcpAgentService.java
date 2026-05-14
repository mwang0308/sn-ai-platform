package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 基于 Spring AI 自动 Tool Calling 的 MCP Agent：
 * 1. 把 MCP 工具直接注册给 ChatClient
 * 2. 由模型自行决定何时调用工具、何时结束
 * 3. 服务端只保留必要的执行日志和工具调用记录
 */
@Service
public class SpringAiReactMcpAgentService {

    private static final Logger log = LoggerFactory.getLogger(SpringAiReactMcpAgentService.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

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
        List<AgentStepLogDto> steps = new ArrayList<>();
        List<ReactAgentToolCallDto> toolCalls = new ArrayList<>();
        List<ToolDescriptor> tools = listTools();
        List<ToolCallback> wrappedCallbacks = wrapCallbacks(runId, toolCalls, steps);

        log.info("[AutoReAct智能体] 开始执行 runId={} conversationId={} userId={} traceId={} question={}",
                runId, request.conversationId(), request.userId(), request.traceId(), trim(request.question(), 200));
        log.info("[AutoReAct智能体] 工具装载完成 runId={} toolsCount={} availableTools={}",
                runId, tools.size(), toolNames(tools));

        steps.add(ReAct.thought("REACT", "初始化自动 Tool Calling Agent，加载 MCP 工具并交给模型自主决策", mapOf(
                "runId", runId,
                "toolsCount", tools.size(),
                "mode", "automatic-tool-calling"
        )));
        steps.add(ReAct.action("LLM", "调用大模型，并启用自动工具调用", mapOf(
                "question", trim(request.question(), 240),
                "tools", toolNames(tools)
        )));

        ChatResponse chatResponse;
        try {
            chatResponse = callModelWithTools(request, wrappedCallbacks);
        } catch (Exception ex) {
            log.error("[AutoReAct智能体] 模型调用失败 runId={} error={}", runId, trim(ex.getMessage(), 300), ex);
            steps.add(ReAct.observation("LLM", "自动 Tool Calling 执行失败", mapOf(
                    "error", ex.getClass().getSimpleName() + ": " + trim(ex.getMessage(), 300)
            )));
            return new ReactAgentExecuteResponse(
                    runId,
                    null,
                    "自动 Tool Calling 执行失败：" + safeText(ex.getMessage(), "unknown error"),
                    false,
                    "llm_call_failed",
                    Math.max(1, toolCalls.size() + 1),
                    toolNames(tools),
                    List.copyOf(toolCalls),
                    List.copyOf(steps)
            );
        }

        String finalAnswer = extractFinalAnswer(chatResponse);
        boolean completed = StringUtils.hasText(finalAnswer);
        String stopReason = completed ? "final_answer" : "empty_response";

        steps.add(ReAct.observation("LLM", "模型执行完成，已返回最终答案", mapOf(
                "completed", completed,
                "toolCallsCount", toolCalls.size(),
                "hasToolCalls", chatResponse != null && chatResponse.hasToolCalls(),
                "finalAnswer", trim(finalAnswer, 240)
        )));

        log.info("[AutoReAct智能体] 执行结束 runId={} completed={} stopReason={} toolCallsCount={} finalAnswer={}",
                runId, completed, stopReason, toolCalls.size(), trim(finalAnswer, 300));

        return new ReactAgentExecuteResponse(
                runId,
                completed ? finalAnswer : null,
                completed ? null : "模型未返回最终答案。",
                completed,
                stopReason,
                Math.max(1, toolCalls.size() + 1),
                toolNames(tools),
                List.copyOf(toolCalls),
                List.copyOf(steps)
        );
    }

    private ChatResponse callModelWithTools(ReactAgentExecuteRequest request, List<ToolCallback> wrappedCallbacks)
            throws InterruptedException, ExecutionException, TimeoutException {
        int timeoutSeconds = Math.max(1, props == null ? 20 : props.getLlmTimeoutSeconds());
        String systemPrompt = buildSystemPrompt();
        String userPrompt = buildUserPrompt(request);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = executor.submit(() -> chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .toolCallbacks(wrappedCallbacks)
                    .call()
                    .chatResponse());
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        }
    }

    private List<ToolDescriptor> listTools() {
        List<ToolDescriptor> tools = new ArrayList<>();
        for (ToolCallback callback : mcpToolCallbacks.getToolCallbacks()) {
            ToolDefinition definition = callback.getToolDefinition();
            tools.add(new ToolDescriptor(
                    definition.name(),
                    shortToolName(definition.name()),
                    definition.description(),
                    definition.inputSchema(),
                    callback
            ));
        }
        return tools;
    }

    private List<ToolCallback> wrapCallbacks(String runId, List<ReactAgentToolCallDto> toolCalls, List<AgentStepLogDto> steps) {
        List<ToolCallback> wrapped = new ArrayList<>();
        for (ToolCallback callback : mcpToolCallbacks.getToolCallbacks()) {
            wrapped.add(new RecordingToolCallback(callback, runId, toolCalls, steps, objectMapper));
        }
        return wrapped;
    }

    private String buildSystemPrompt() {
        return """
                你是企业智能体。
                你可以自动调用系统提供的工具来完成任务，不需要手工输出 ReAct JSON，也不需要描述你正处于第几步。

                执行规则：
                1. 当工具能帮助你获取更准确的信息时，直接调用工具。
                2. 工具返回后，继续判断是否需要更多工具。
                3. 信息足够时，直接输出最终自然语言答案。
                4. 不要输出伪造的工具调用结果。
                5. 如果工具不足以解决问题，要明确说明限制并给出下一步建议。
                """;
    }

    private String buildUserPrompt(ReactAgentExecuteRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户问题：\n").append(request.question()).append("\n\n");
        if (StringUtils.hasText(request.conversationId())) {
            sb.append("conversationId=").append(request.conversationId()).append('\n');
        }
        if (StringUtils.hasText(request.userId())) {
            sb.append("userId=").append(request.userId()).append('\n');
        }
        if (StringUtils.hasText(request.traceId())) {
            sb.append("traceId=").append(request.traceId()).append('\n');
        }
        sb.append("\n请按需自动调用工具，并最终直接返回给用户的答案。");
        return sb.toString();
    }

    private String extractFinalAnswer(ChatResponse chatResponse) {
        if (chatResponse == null || chatResponse.getResult() == null || chatResponse.getResult().getOutput() == null) {
            return null;
        }
        String text = chatResponse.getResult().getOutput().getText();
        return StringUtils.hasText(text) ? text.trim() : null;
    }

    private static List<String> toolNames(List<ToolDescriptor> tools) {
        return tools.stream().map(ToolDescriptor::displayName).toList();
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

    private static String safeText(String text, String fallback) {
        return StringUtils.hasText(text) ? text.trim() : fallback;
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
    }

    private static final class RecordingToolCallback implements ToolCallback {

        private final ToolCallback delegate;
        private final String runId;
        private final List<ReactAgentToolCallDto> toolCalls;
        private final List<AgentStepLogDto> steps;
        private final ObjectMapper objectMapper;

        private RecordingToolCallback(
                ToolCallback delegate,
                String runId,
                List<ReactAgentToolCallDto> toolCalls,
                List<AgentStepLogDto> steps,
                ObjectMapper objectMapper
        ) {
            this.delegate = delegate;
            this.runId = runId;
            this.toolCalls = toolCalls;
            this.steps = steps;
            this.objectMapper = objectMapper;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public String call(String toolInput) {
            return execute(toolInput);
        }

        @Override
        public String call(String toolInput, org.springframework.ai.chat.model.ToolContext toolContext) {
            return execute(toolInput);
        }

        private String execute(String toolInput) {
            String toolName = displayName(getToolDefinition().name());
            Map<String, Object> inputMap = parseJson(toolInput, objectMapper);
            log.info("[AutoReAct智能体] 工具调用开始 runId={} tool={} qualifiedTool={} toolInput={}",
                    runId, toolName, getToolDefinition().name(), trim(toolInput, 300));
            steps.add(ReAct.action("MCP", "模型自动调用工具：" + toolName, mapOf(
                    "tool", toolName,
                    "qualifiedToolName", getToolDefinition().name(),
                    "toolInput", inputMap
            )));
            try {
                String result = delegate.call(toolInput);
                toolCalls.add(new ReactAgentToolCallDto(toolName, inputMap, result, Instant.now()));
                steps.add(ReAct.observation("MCP", "工具调用完成", mapOf(
                        "tool", toolName,
                        "toolResult", trim(result, 400)
                )));
                log.info("[AutoReAct智能体] 工具调用完成 runId={} tool={} toolResult={}",
                        runId, toolName, trim(result, 300));
                return result;
            } catch (Exception ex) {
                steps.add(ReAct.observation("MCP", "工具调用失败", mapOf(
                        "tool", toolName,
                        "error", ex.getClass().getSimpleName() + ": " + trim(ex.getMessage(), 300)
                )));
                log.error("[AutoReAct智能体] 工具调用失败 runId={} tool={} error={}",
                        runId, toolName, trim(ex.getMessage(), 300), ex);
                throw ex;
            }
        }

        private static Map<String, Object> parseJson(String text, ObjectMapper objectMapper) {
            if (!StringUtils.hasText(text)) {
                return Map.of();
            }
        try {
            return objectMapper.readValue(text, MAP_TYPE);
        } catch (Exception ex) {
            log.warn("[AutoReAct智能体] 工具返回 JSON 解析失败，按 raw 返回 text={}", trim(text, 500), ex);
            return Map.of("raw", text);
        }
    }

        private static String displayName(String qualifiedName) {
            String shortName = shortToolName(qualifiedName);
            return shortName.isBlank() ? qualifiedName : shortName;
        }
    }
}
