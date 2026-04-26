package org.sn.demo.toy;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Properties;
import java.util.List;
import java.util.Set;

/**
 * 一个“完全独立、只为学习”的 LangChain4j ReAct 风格示例：
 * - 不依赖本项目其它任何类
 * - 工具、Agent、入口都在一个文件里
 * - 默认走本地 Ollama（OpenAI-compatible 接口）
 */
public final class LangChain4jOllamaReactToy {

    private static final String DEFAULT_BASE_URL = "http://192.168.0.104:11434/v1";
    private static final String DEFAULT_MODEL = "gpt-oss:20b-32k";
    private static final boolean VERBOSE = true;

    public static void main(String[] args) {
        run();
    }

    public static void run() {
        Properties cfg = loadToyProperties();
        String baseUrl = cfg.getProperty("toy.ollama.baseUrl", DEFAULT_BASE_URL).trim();
        String model = cfg.getProperty("toy.ollama.model", DEFAULT_MODEL).trim();
        double temperature = parseDouble(cfg.getProperty("toy.ollama.temperature", "0.2"), 0.2);
        String prompt = cfg.getProperty("toy.prompt", "请结合今天日期写个复盘会通知").trim();

        log("开始执行（本地 Ollama）；baseUrl=" + baseUrl + "；model=" + model + "；temperature=" + temperature);
        log("用户问题：\n" + prompt);

        try {
            String answer = reactChat(baseUrl, model, temperature, prompt);
            log("最终回答：\n" + (answer == null ? "" : answer));
        } catch (Exception e) {
            log("执行异常：" + e.getClass().getSimpleName() + "：" + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    /** LangChain4j ReAct 风格：模型 + 工具，交由模型决定何时调用工具。 */
    public static String reactChat(String baseUrl, String modelName, double temperature, String userText) {
        log("开始构建 OpenAiChatModel");
        OpenAiChatModel.OpenAiChatModelBuilder builder = OpenAiChatModel.builder()
                // Ollama 本地不需要 key，但 OpenAI-compatible 客户端通常要求一个字段。
                .apiKey("ollama")
                .baseUrl(baseUrl)
                .modelName(modelName)
                .temperature(temperature);

        // 版本支持的话会打印请求/响应；不支持也不影响运行。
        tryEnableRequestResponseLogging(builder);

        ChatModel model = new LoggingChatModel(builder.build());

        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(model)
                .tools(new Tools())
                .build();

        log("开始调用 assistant.chat(...)");
        return assistant.chat(userText);
    }

    interface Assistant {
        @SystemMessage("""
                你是一个采用 ReAct 风格的企业助理。
                当问题需要日期、制度摘要、模板时，优先调用工具，再组织回答。
                回答要简洁，中文输出。
                """)
        String chat(@UserMessage String userMessage);
    }

    static final class Tools {

        @Tool("获取今天的日期，格式为 yyyy-MM-dd")
        String today() {
            String v = java.time.LocalDate.now().toString();
            logTool("调用工具 today，返回：" + v);
            return v;
        }

        @Tool("查询差旅报销制度摘要（示例数据）")
        String travelPolicySummary() {
            String v = """
                    差旅报销规则摘要（示例）：
                    1. 机票/火车票/住宿费需要合法票据。
                    2. 打车、餐补按公司标准执行。
                    3. 超标费用需主管审批。
                    4. 出差结束后 7 天内提交报销单。
                    """;
            logTool("调用工具 travelPolicySummary");
            return v;
        }

        @Tool("生成会议通知（示例模板）")
        String createMeetingNotice(
                @P("会议主题") String topic,
                @P("会议时间") String time,
                @P("参会对象") String participants) {
            String v = "会议通知：请" + participants + "于" + time + "参加“" + topic + "”会议，请准时参加。";
            logTool("调用工具 createMeetingNotice，topic=" + topic + "，time=" + time + "，participants=" + participants);
            return v;
        }
    }

    private static void tryEnableRequestResponseLogging(OpenAiChatModel.OpenAiChatModelBuilder builder) {
        try {
            var m1 = builder.getClass().getMethod("logRequests", boolean.class);
            var m2 = builder.getClass().getMethod("logResponses", boolean.class);
            m1.invoke(builder, true);
            m2.invoke(builder, true);
            log("已开启模型请求/响应日志");
        } catch (Exception ignored) {
            log("当前版本不支持模型请求/响应日志，继续执行");
        }
    }

    private static void log(String msg) {
        if (!VERBOSE) {
            return;
        }
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    private static void logTool(String msg) {
        log("工具日志：" + msg);
    }

    private static Properties loadToyProperties() {
        Properties p = new Properties();
        try (InputStream in = LangChain4jOllamaReactToy.class.getClassLoader().getResourceAsStream("toy.properties")) {
            if (in != null) {
                // 允许 toy.properties 直接使用 UTF-8 中文（同时也兼容 \\uXXXX 这种 Unicode 转义写法）
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            log("读取 toy.properties 失败：" + e.getMessage());
        }
        return p;
    }

    private static double parseDouble(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /**
     * 打印 LangChain4j 的“每一轮模型调用”请求与响应：
     * - 初始请求
     * - 工具调用后的追加请求
     */
    static final class LoggingChatModel implements ChatModel {
        private final ChatModel delegate;

        LoggingChatModel(ChatModel delegate) {
            this.delegate = delegate;
        }

        @Override
        public ChatRequestParameters defaultRequestParameters() {
            // IMPORTANT:
            // OpenAiChatModel.doChat() 强制要求 OpenAiChatRequestParameters。
            // 如果 wrapper 不透传 defaultRequestParameters()，LangChain4j 会用 DefaultChatRequestParameters，导致强转失败。
            return delegate.defaultRequestParameters();
        }

        @Override
        public List<ChatModelListener> listeners() {
            return delegate.listeners();
        }

        @Override
        public ModelProvider provider() {
            return delegate.provider();
        }

        @Override
        public Set<Capability> supportedCapabilities() {
            return delegate.supportedCapabilities();
        }

        @Override
        public ChatResponse doChat(ChatRequest request) {
            if (!VERBOSE) {
                return delegate.doChat(request);
            }

            long startNanos = System.nanoTime();
            log("模型调用：开始");
            log("模型调用：请求摘要：" + summarizeRequest(request));
            try {
                ChatResponse resp = delegate.doChat(request);
                long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
                log("模型调用：结束，耗时 " + tookMs + "ms");
                log("模型调用：响应摘要：" + summarizeResponse(resp));
                return resp;
            } catch (Exception e) {
                long tookMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
                log("模型调用：异常，耗时 " + tookMs + "ms：" + e.getClass().getSimpleName() + "：" + e.getMessage());
                throw e;
            }
        }

        private static String summarizeRequest(ChatRequest request) {
            if (request == null) {
                return "(null)";
            }
            try {
                int msgCount = request.messages() == null ? 0 : request.messages().size();
                int toolCount = request.toolSpecifications() == null ? 0 : request.toolSpecifications().size();
                return "messages=" + msgCount + "，toolSpecifications=" + toolCount + "，parameters=" + safeToString(request.parameters());
            } catch (Exception e) {
                return "(无法读取请求详情：" + e.getMessage() + ")";
            }
        }

        private static String summarizeResponse(ChatResponse resp) {
            if (resp == null) {
                return "(null)";
            }
            try {
                String text = resp.aiMessage() == null ? "" : safeToString(resp.aiMessage().text());
                if (text.length() > 160) {
                    text = text.substring(0, 160) + "...";
                }

                int toolCalls = 0;
                try {
                    // 兼容不同 message 结构：有些模型会返回 toolCalls/functionCalls
                    var m = resp.aiMessage();
                    if (m != null && m.toolExecutionRequests() != null) {
                        toolCalls = m.toolExecutionRequests().size();
                    }
                } catch (Exception ignored) {
                }

                return "text=" + text + "，toolCalls=" + toolCalls + "，metadata=" + safeToString(resp.metadata());
            } catch (Exception e) {
                return "(无法读取响应详情：" + e.getMessage() + ")";
            }
        }

        private static String safeToString(Object o) {
            if (o == null) {
                return "null";
            }
            try {
                return String.valueOf(o);
            } catch (Exception e) {
                return "(toString 失败：" + e.getMessage() + ")";
            }
        }
    }
}
