package org.sn.demo.toy.springai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import reactor.core.publisher.Flux;

/**
 * 一个“把链路走通”的 Spring AI 教学示例：
 *
 * 1. 使用 OpenAI-compatible 方式连接 Ollama
 * 2. 使用 Spring AI MCP Client 连接独立的 mcp-service
 * 3. 把远程 MCP 工具注册给大模型做 Tool Calling
 * 4. 打印关键日志，方便观察：
 *    - 发给模型的 Prompt
 *    - 模型每轮输出（是否包含 tool call）
 *    - ToolCallback 的入参与返回
 *    - 最终回答
 *
 * 运行前提：
 * - mcp-service 已启动
 * - Ollama 已启动，并且模型已准备好
 */
public final class SpringAiMcpOllamaToolCallingToy {

    private static final boolean VERBOSE = true;
    private static final String DEFAULT_OLLAMA_BASE_URL = "http://192.168.0.104:11434/v1";
    private static final String DEFAULT_OLLAMA_MODEL = "gpt-oss:20b-32k";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SpringAiMcpOllamaToolCallingToy() {}

    public static void main(String[] args) {
        Properties cfg = loadProperties();

        ConfigurableApplicationContext context = new SpringApplicationBuilder(App.class)
                .web(WebApplicationType.NONE)
                .properties(buildProperties(cfg))
                .run(args);

        try {
            run(context, cfg);
        } finally {
            context.close();
        }
    }

    private static void run(ConfigurableApplicationContext context, Properties cfg) {
        ChatModel rawModel = context.getBean(ChatModel.class);
        ToolCallbackProvider remoteMcpTools = context.getBean("mcpToolCallbacks", ToolCallbackProvider.class);

        ToolCallbackProvider loggingTools = new LoggingToolCallbackProvider(remoteMcpTools);
        String ollamaBaseUrl = normalizeOpenAiBaseUrl(cfg.getProperty("toy.mcp.ollama.baseUrl", DEFAULT_OLLAMA_BASE_URL));
        String ollamaModel = cfg.getProperty("toy.mcp.ollama.model", DEFAULT_OLLAMA_MODEL).trim();
        LoggingChatModel loggingChatModel = new LoggingChatModel(rawModel, ollamaBaseUrl, ollamaModel, loggingTools);

        log("MCP 工具清单：");
        for (ToolCallback callback : loggingTools.getToolCallbacks()) {
            ToolDefinition def = callback.getToolDefinition();
            log(" - 工具名=" + def.name() + "，描述=" + def.description());
            log("   输入参数结构=" + def.inputSchema());
        }

        log("Ollama 连接信息：");
        log(" - 基础地址=" + ollamaBaseUrl);
        log(" - 聊天补全接口=" + ollamaBaseUrl + "/v1/chat/completions");
        log(" - 模型名=" + ollamaModel);

        ChatClient chatClient = ChatClient.create(loggingChatModel);

        String userPrompt = cfg.getProperty(
                        "toy.mcp.ollama.prompt",
                        "请严格按下面步骤执行："
                                + "先调用 now 获取当前时间；"
                                + "再调用 add 计算 7 + 35；"
                                + "再调用 echo 回显“mcp tool calling works”；"
                                + "最后用中文总结整个调用过程，并把每个工具的结果列出来。")
                .trim();

        String systemPrompt = """
                你是一个演示型 AI 助手。
                你必须优先使用工具，不要自己伪造工具结果。
                当用户明确要求你调用工具时，你必须真的调用工具。
                最终请用中文回答，并分成以下三部分：
                1. 工具调用顺序
                2. 每个工具的返回结果
                3. 最终结论
                """;

        log("开始执行 Ollama + MCP + Tool Calling 联调示例");
        log("系统提示词：\n" + systemPrompt);
        log("用户提示词：\n" + userPrompt);

        long startNanos = System.nanoTime();
        String answer = chatClient.prompt()
                .system(systemPrompt)
                .user(userPrompt)
                .toolCallbacks(loggingTools)
                .call()
                .content();

        long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
        log("最终回答（耗时 " + tookMs + "ms）：\n" + answer);
    }

    private static Map<String, Object> buildProperties(Properties cfg) {
        String baseUrl = normalizeOpenAiBaseUrl(cfg.getProperty("toy.mcp.ollama.baseUrl", DEFAULT_OLLAMA_BASE_URL));
        String model = cfg.getProperty("toy.mcp.ollama.model", DEFAULT_OLLAMA_MODEL).trim();
        String temperature = cfg.getProperty("toy.mcp.ollama.temperature", "0.2").trim();
        String mcpUrl = cfg.getProperty("toy.mcp.server.url", "http://127.0.0.1:7775").trim();

        return Map.ofEntries(
                Map.entry("spring.main.banner-mode", "off"),
                Map.entry("spring.ai.openai.base-url", baseUrl),
                Map.entry("spring.ai.openai.api-key", "ollama"),
                Map.entry("spring.ai.openai.chat.options.model", model),
                Map.entry("spring.ai.openai.chat.options.temperature", temperature),
                Map.entry("spring.ai.retry.max-attempts", "1"),
                Map.entry(
                        "spring.autoconfigure.exclude",
                        String.join(
                                ",",
                                "org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration",
                                "org.springframework.ai.model.openai.autoconfigure.OpenAiImageAutoConfiguration",
                                "org.springframework.ai.model.openai.autoconfigure.OpenAiModerationAutoConfiguration",
                                "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioSpeechAutoConfiguration",
                                "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAgentAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAsyncToolCallingManagerAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeChatAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeEmbeddingAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeRerankAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeImageAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeVideoAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAudioSpeechAutoConfiguration",
                                "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAudioTranscriptionAutoConfiguration")),
                Map.entry("spring.ai.mcp.client.enabled", "true"),
                Map.entry("spring.ai.mcp.client.type", "SYNC"),
                Map.entry("spring.ai.mcp.client.name", "agent-collab-demo-ollama-client"),
                Map.entry("spring.ai.mcp.client.version", "1.0.0"),
                Map.entry("spring.ai.mcp.client.sse.connections.demo-server.url", mcpUrl),
                Map.entry("spring.ai.mcp.client.sse.connections.demo-server.sse-endpoint", "/sse"),
                Map.entry("spring.ai.mcp.client.sse.connections.demo-server.message-endpoint", "/mcp/messages"),
                Map.entry("logging.level.org.springframework.ai", "INFO"),
                Map.entry("logging.level.io.modelcontextprotocol", "INFO"));
    }

    private static Properties loadProperties() {
        Properties p = new Properties();
        try (InputStream in = SpringAiMcpOllamaToolCallingToy.class.getClassLoader()
                .getResourceAsStream("mcp-ollama.properties")) {
            if (in != null) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            log("读取 mcp-ollama.properties 失败：" + e.getMessage());
        }
        return p;
    }

    private static String normalizeOpenAiBaseUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String v = raw.trim();
        if (v.endsWith("/v1/")) {
            return v.substring(0, v.length() - 4);
        }
        if (v.endsWith("/v1")) {
            return v.substring(0, v.length() - 3);
        }
        return v;
    }

    private static void log(String msg) {
        if (!VERBOSE) {
            return;
        }
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    /**
     * 包一层 ChatModel，把“模型收到什么、返回什么”打出来。
     */
    static final class LoggingChatModel implements ChatModel {

        private final ChatModel delegate;
        private final String ollamaBaseUrl;
        private final String ollamaModel;
        private final ToolCallbackProvider toolCallbackProvider;

        LoggingChatModel(
                ChatModel delegate,
                String ollamaBaseUrl,
                String ollamaModel,
                ToolCallbackProvider toolCallbackProvider) {
            this.delegate = delegate;
            this.ollamaBaseUrl = ollamaBaseUrl;
            this.ollamaModel = ollamaModel;
            this.toolCallbackProvider = toolCallbackProvider;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            long startNanos = System.nanoTime();
            log("[LLM] 开始调用模型");
            log("[LLM] 本轮发送给模型的消息：\n" + summarizePrompt(prompt));
            log("[LLM] 模型参数=" + prompt.getOptions());
            log("[OLLAMA] 即将向 Ollama 发起请求");
            log("[OLLAMA] 请求地址=" + ollamaBaseUrl + "/v1/chat/completions");
            log("[OLLAMA] 使用模型=" + ollamaModel);
            log("[OLLAMA] 本轮可用工具=" + summarizeTools(toolCallbackProvider));
            log("[OLLAMA] 请求体预览：\n" + buildRequestPreview(prompt, ollamaModel, toolCallbackProvider));

            try {
                ChatResponse response = delegate.call(prompt);
                long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
                log("[LLM] 模型调用完成，耗时=" + tookMs + "ms");
                log("[LLM] 模型响应摘要：\n" + summarizeResponse(response));
                log("[OLLAMA] 响应体预览：\n" + buildResponsePreview(response));
                log("[OLLAMA] Ollama 请求已完成，耗时=" + tookMs + "ms");
                return response;
            } catch (Exception e) {
                long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
                log("[LLM] 模型调用异常，耗时=" + tookMs + "ms，异常="
                        + e.getClass().getSimpleName() + "：" + e.getMessage());
                log("[OLLAMA] Ollama 请求异常，请检查地址、模型名或服务状态");
                throw e;
            }
        }

        @Override
        public ChatOptions getDefaultOptions() {
            return delegate.getDefaultOptions();
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return delegate.stream(prompt);
        }

        private static String summarizePrompt(Prompt prompt) {
            if (prompt == null || prompt.getInstructions() == null) {
                return "（空）";
            }
            return prompt.getInstructions().stream()
                    .map(LoggingChatModel::summarizeMessage)
                    .collect(Collectors.joining("\n"));
        }

        private static String summarizeMessage(Message message) {
            String text = message == null ? "" : message.getText();
            if (text == null) {
                text = "";
            }
            if (text.length() > 500) {
                text = text.substring(0, 500) + "...";
            }
            return " - 消息类型=" + (message == null ? "null" : message.getMessageType()) + "，内容=" + text;
        }

        private static String summarizeResponse(ChatResponse response) {
            if (response == null || response.getResult() == null) {
                return "（空）";
            }
            Generation generation = response.getResult();
            AssistantMessage output = generation.getOutput();
            StringBuilder sb = new StringBuilder();
            sb.append("是否包含工具调用=").append(response.hasToolCalls()).append('\n');
            if (output != null) {
                sb.append("模型文本输出=").append(output.getText()).append('\n');
                if (output.hasToolCalls() && output.getToolCalls() != null && !output.getToolCalls().isEmpty()) {
                    sb.append("工具调用明细=").append('\n');
                    for (AssistantMessage.ToolCall toolCall : output.getToolCalls()) {
                        sb.append("  - 工具名=").append(toolCall.name()).append('\n');
                        sb.append("    调用ID=").append(toolCall.id()).append('\n');
                        sb.append("    参数=").append(prettyJsonString(toolCall.arguments())).append('\n');
                    }
                } else {
                    sb.append("工具调用明细=（本轮无工具调用）");
                }
            }
            return sb.toString();
        }

        private static String summarizeTools(ToolCallbackProvider provider) {
            if (provider == null || provider.getToolCallbacks() == null || provider.getToolCallbacks().length == 0) {
                return "（无）";
            }
            return Arrays.stream(provider.getToolCallbacks())
                    .map(callback -> callback.getToolDefinition().name())
                    .collect(Collectors.joining(", "));
        }

        private static String buildRequestPreview(Prompt prompt, String model, ToolCallbackProvider provider) {
            ObjectNode root = MAPPER.createObjectNode();
            root.put("model", model);
            root.put("endpoint", "/v1/chat/completions");

            ObjectNode options = MAPPER.createObjectNode();
            options.put("raw", String.valueOf(prompt == null ? null : prompt.getOptions()));
            root.set("chatOptions", options);

            ArrayNode messages = MAPPER.createArrayNode();
            if (prompt != null && prompt.getInstructions() != null) {
                for (Message message : prompt.getInstructions()) {
                    ObjectNode item = MAPPER.createObjectNode();
                    item.put("role", toRole(message));
                    item.put("content", safeText(message == null ? null : message.getText()));
                    messages.add(item);
                }
            }
            root.set("messages", messages);

            ArrayNode tools = MAPPER.createArrayNode();
            if (provider != null && provider.getToolCallbacks() != null) {
                for (ToolCallback callback : provider.getToolCallbacks()) {
                    ObjectNode tool = MAPPER.createObjectNode();
                    tool.put("type", "function");

                    ObjectNode function = MAPPER.createObjectNode();
                    function.put("name", callback.getToolDefinition().name());
                    function.put("description", callback.getToolDefinition().description());
                    function.put("parameters", callback.getToolDefinition().inputSchema());
                    tool.set("function", function);
                    tools.add(tool);
                }
            }
            root.set("tools", tools);

            return prettyJson(root);
        }

        private static String buildResponsePreview(ChatResponse response) {
            ObjectNode root = MAPPER.createObjectNode();
            root.put("hasToolCalls", response != null && response.hasToolCalls());

            if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
                return prettyJson(root);
            }

            AssistantMessage output = response.getResult().getOutput();
            root.put("content", safeText(output.getText()));

            ArrayNode toolCalls = MAPPER.createArrayNode();
            if (output.getToolCalls() != null) {
                for (AssistantMessage.ToolCall toolCall : output.getToolCalls()) {
                    ObjectNode item = MAPPER.createObjectNode();
                    item.put("id", toolCall.id());
                    item.put("type", String.valueOf(toolCall.type()));
                    item.put("name", toolCall.name());
                    item.put("arguments", toolCall.arguments());
                    toolCalls.add(item);
                }
            }
            root.set("toolCalls", toolCalls);

            return prettyJson(root);
        }

        private static String toRole(Message message) {
            if (message == null || message.getMessageType() == null) {
                return "unknown";
            }
            return switch (message.getMessageType()) {
                case SYSTEM -> "system";
                case USER -> "user";
                case ASSISTANT -> "assistant";
                case TOOL -> "tool";
            };
        }

        private static String safeText(String text) {
            if (text == null) {
                return "";
            }
            if (text.length() > 2000) {
                return text.substring(0, 2000) + "...";
            }
            return text;
        }

        private static String prettyJson(ObjectNode node) {
            try {
                return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node);
            } catch (JsonProcessingException e) {
                return String.valueOf(node);
            }
        }

        private static String prettyJsonString(String raw) {
            if (raw == null || raw.isBlank()) {
                return "（空）";
            }
            try {
                return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(MAPPER.readTree(raw));
            } catch (Exception e) {
                return raw;
            }
        }
    }

    /**
     * 包一层 ToolCallbackProvider，把“模型调用工具”的细节打出来。
     *
     * 注意：
     * 这里包装的是 MCP Client 暴露出来的远程工具。
     * 所以当你看到这里打印日志时，说明：
     * - 模型已经决定要调工具了
     * - Spring AI 正在通过 MCP Client 去调用远程 mcp-service
     */
    static final class LoggingToolCallbackProvider implements ToolCallbackProvider {

        private final ToolCallback[] callbacks;

        LoggingToolCallbackProvider(ToolCallbackProvider delegate) {
            this.callbacks = Arrays.stream(delegate.getToolCallbacks())
                    .map(LoggingToolCallback::new)
                    .toArray(ToolCallback[]::new);
        }

        @Override
        public ToolCallback[] getToolCallbacks() {
            return callbacks;
        }
    }

    static final class LoggingToolCallback implements ToolCallback {

        private final ToolCallback delegate;

        LoggingToolCallback(ToolCallback delegate) {
            this.delegate = delegate;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public String call(String toolInput) {
            return logAndCall(toolInput, null);
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            return logAndCall(toolInput, toolContext);
        }

        private String logAndCall(String toolInput, ToolContext toolContext) {
            long startNanos = System.nanoTime();
            String toolName = delegate.getToolDefinition().name();
            log("[模型->工具] 模型决定调用工具，工具名=" + toolName);
            log("[模型->工具] 工具参数 JSON：\n" + prettyToolInput(toolInput));
            if (toolContext != null) {
                log("[TOOL] 工具上下文=" + toolContext);
            }

            try {
                String result = delegate.call(toolInput, toolContext);
                long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
                log("[工具->模型] 工具执行完成，工具名=" + toolName + "，耗时=" + tookMs + "ms");
                log("[工具->模型] 工具返回结果=" + result);
                return result;
            } catch (Exception e) {
                long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
                log("[TOOL] 工具执行异常，工具名=" + toolName + "，耗时=" + tookMs + "ms，异常=" + e.getMessage());
                throw e;
            }
        }

        private static String prettyToolInput(String toolInput) {
            if (toolInput == null || toolInput.isBlank()) {
                return "（空）";
            }
            try {
                return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(MAPPER.readTree(toolInput));
            } catch (Exception e) {
                return toolInput;
            }
        }
    }

    @SpringBootApplication
    static class App {}
}
