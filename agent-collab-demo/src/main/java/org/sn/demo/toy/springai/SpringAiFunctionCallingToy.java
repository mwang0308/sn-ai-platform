package org.sn.demo.toy.springai;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Spring AI + Function Calling（Tool Calling）最小示例：
 * - 通过 ChatClient 注册工具（函数），让模型按需调用
 * - 支持 OpenAI-compatible endpoint（Ollama / DashScope compatible-mode）以及 DashScope 原生 starter
 *
 * 配置来源：classpath: toy.properties
 * - toy.provider = ollama | dashscope | dashscope-compatible
 * - toy.ollama.baseUrl / toy.ollama.model / toy.ollama.temperature
 * - toy.dashscope.model / toy.dashscope.apiKey（可选；否则从环境变量 aliyun_token 读取）
 * - toy.dashscope.compat.baseUrl / toy.dashscope.compat.model / toy.dashscope.compat.temperature
 */
public final class SpringAiFunctionCallingToy {

    private static final String DEFAULT_DASHSCOPE_MODEL = "qwen-plus";
    private static final String DEFAULT_OLLAMA_BASE_URL = "http://192.168.0.104:11434/v1";
    private static final String DEFAULT_OLLAMA_MODEL = "gpt-oss:20b-32k";
    private static final String DEFAULT_DASHSCOPE_COMPAT_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1";

    private static final boolean VERBOSE = true;

    private SpringAiFunctionCallingToy() {}

    public static void main(String[] args) {
        // Maven exec:java can hang if HTTP client threads linger; terminate explicitly for this teaching demo.
        try {
            run();
            System.exit(0);
        } catch (Exception e) {
            e.printStackTrace(System.out);
            System.exit(1);
        }
    }

    public static void run() {
        Properties cfg = loadToyProperties();

        ProviderMode mode = ProviderMode.parse(cfg.getProperty("toy.provider", "ollama"));
        String prompt = cfg.getProperty(
                        "toy.prompt",
                        "请生成一份项目复盘会通知。如果需要日期或模板，请调用工具。")
                .trim();

        String dashscopeModel = cfg.getProperty("toy.dashscope.model", DEFAULT_DASHSCOPE_MODEL).trim();
        String dashscopeApiKey = cfg.getProperty("toy.dashscope.apiKey");
        if (isBlank(dashscopeApiKey) && mode != ProviderMode.OLLAMA) {
            dashscopeApiKey = loadAliyunToken();
        }
        dashscopeApiKey = dashscopeApiKey == null ? "" : dashscopeApiKey.trim();

        String ollamaBaseUrl = cfg.getProperty("toy.ollama.baseUrl", DEFAULT_OLLAMA_BASE_URL).trim();
        String ollamaModel = cfg.getProperty("toy.ollama.model", DEFAULT_OLLAMA_MODEL).trim();
        double ollamaTemperature = parseDouble(cfg.getProperty("toy.ollama.temperature", "0.2"), 0.2);

        String dashscopeCompatBaseUrl =
                cfg.getProperty("toy.dashscope.compat.baseUrl", DEFAULT_DASHSCOPE_COMPAT_BASE_URL).trim();
        String dashscopeCompatModel = cfg.getProperty("toy.dashscope.compat.model", dashscopeModel).trim();
        double dashscopeCompatTemperature =
                parseDouble(cfg.getProperty("toy.dashscope.compat.temperature", "0.2"), 0.2);

        if (mode == ProviderMode.DASHSCOPE && isBlank(dashscopeApiKey)) {
            log("toy.provider=dashscope 需要配置 aliyun_token 或 toy.dashscope.apiKey");
            return;
        }
        if (mode == ProviderMode.DASHSCOPE_COMPAT && isBlank(dashscopeApiKey)) {
            log("toy.provider=dashscope-compatible 需要配置 aliyun_token 或 toy.dashscope.apiKey");
            return;
        }

        String modelForLog = switch (mode) {
            case DASHSCOPE -> dashscopeModel;
            case OLLAMA -> ollamaModel;
            case DASHSCOPE_COMPAT -> dashscopeCompatModel;
        };
        String baseUrlForLog = switch (mode) {
            case DASHSCOPE -> "(dashscope default)";
            case OLLAMA -> normalizeOpenAiBaseUrl(ollamaBaseUrl);
            case DASHSCOPE_COMPAT -> normalizeOpenAiBaseUrl(dashscopeCompatBaseUrl);
        };

        log("Spring AI Function Calling Toy；provider=" + mode.id + "；baseUrl=" + baseUrlForLog + "；model=" + modelForLog);
        log("用户问题：\n" + prompt);

        try {
            String answer = chat(mode, dashscopeApiKey, dashscopeModel, ollamaBaseUrl, ollamaModel, ollamaTemperature,
                    dashscopeCompatBaseUrl, dashscopeCompatModel, dashscopeCompatTemperature, prompt);
            log("最终回答：\n" + answer);
        } catch (Exception e) {
            log("执行异常：" + e.getClass().getSimpleName() + "：" + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    private static String chat(
            ProviderMode mode,
            String dashscopeApiKey,
            String dashscopeModel,
            String ollamaBaseUrl,
            String ollamaModel,
            double ollamaTemperature,
            String dashscopeCompatBaseUrl,
            String dashscopeCompatModel,
            double dashscopeCompatTemperature,
            String userText) {

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(App.class)
                .web(WebApplicationType.NONE)
                .properties(buildProperties(mode, dashscopeApiKey, dashscopeModel, ollamaBaseUrl, ollamaModel, ollamaTemperature,
                        dashscopeCompatBaseUrl, dashscopeCompatModel, dashscopeCompatTemperature))
                .run()) {

            ChatModel chatModel = context.getBean(ChatModel.class);
            log("ChatModel=" + chatModel.getClass().getName());

            ChatClient client = ChatClient.builder(chatModel).build();

            // Spring AI 里，tools 就是 function calling：模型会决定是否调用、调用哪个、以及参数如何填。
            String content = client.prompt()
                    .system("你是一个简洁的企业助理。需要日期或通知模板时请调用工具。输出中文，避免冗长。")
                    .user(userText)
                    .options(ChatOptions.builder().build())
                    .tools(new Functions())
                    .call()
                    .content();

            return content == null ? "" : content;
        }
    }

    private static Map<String, Object> buildProperties(
            ProviderMode mode,
            String dashscopeApiKey,
            String dashscopeModel,
            String ollamaBaseUrl,
            String ollamaModel,
            double ollamaTemperature,
            String dashscopeCompatBaseUrl,
            String dashscopeCompatModel,
            double dashscopeCompatTemperature) {

        Map<String, Object> p = new HashMap<>();
        p.put("spring.main.banner-mode", "off");
        p.put("logging.level.root", "WARN");
        p.put("logging.level.org.springframework.ai", "DEBUG");
        p.put("logging.level.com.alibaba.cloud.ai", "DEBUG");

        switch (mode) {
            case DASHSCOPE -> {
                p.put("spring.ai.dashscope.api-key", dashscopeApiKey);
                p.put("spring.ai.dashscope.chat.options.model", dashscopeModel);
            }
            case OLLAMA -> {
                excludeDashscopeAutoConfigurations(p);
                p.put("spring.ai.openai.base-url", normalizeOpenAiBaseUrl(ollamaBaseUrl));
                p.put("spring.ai.openai.api-key", "ollama");
                p.put("spring.ai.openai.chat.options.model", ollamaModel);
                p.put("spring.ai.openai.chat.options.temperature", String.valueOf(ollamaTemperature));
            }
            case DASHSCOPE_COMPAT -> {
                excludeDashscopeAutoConfigurations(p);
                p.put("spring.ai.openai.base-url", normalizeOpenAiBaseUrl(dashscopeCompatBaseUrl));
                p.put("spring.ai.openai.api-key", dashscopeApiKey);
                p.put("spring.ai.openai.chat.options.model", dashscopeCompatModel);
                p.put("spring.ai.openai.chat.options.temperature", String.valueOf(dashscopeCompatTemperature));
            }
        }

        return p;
    }

    private static void excludeDashscopeAutoConfigurations(Map<String, Object> p) {
        p.put(
                "spring.autoconfigure.exclude",
                String.join(
                        ",",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAgentAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAsyncToolCallingManagerAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeChatAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeEmbeddingAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeRerankAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeImageAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeVideoAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAudioSpeechAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAudioTranscriptionAutoConfiguration"));
    }

    /**
     * Spring AI OpenAI starter expects base URL without the trailing "/v1",
     * while many OpenAI-compatible endpoints (Ollama/DashScope) are commonly documented with "/v1".
     */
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

    static final class Functions {

        @Tool(description = "获取今天的日期，格式为 yyyy-MM-dd")
        public String today() {
            String v = java.time.LocalDate.now().toString();
            log("tool=today -> " + v);
            return v;
        }

        @Tool(description = "生成会议通知模板")
        public String createMeetingNotice(
                @ToolParam(description = "会议主题") String topic,
                @ToolParam(description = "会议时间") String time,
                @ToolParam(description = "参会对象") String participants) {
            String v = "会议通知：请" + participants + "于" + time + "参加“" + topic + "”会议，请准时参加。";
            log("tool=createMeetingNotice -> topic=" + topic + ", time=" + time + ", participants=" + participants);
            return v;
        }
    }

    private static Properties loadToyProperties() {
        Properties p = new Properties();
        try (InputStream in = SpringAiFunctionCallingToy.class.getClassLoader().getResourceAsStream("toy.properties")) {
            if (in != null) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            log("读取 toy.properties 失败：" + e.getMessage());
        }
        return p;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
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

    private static String loadAliyunToken() {
        String token = System.getenv("aliyun_token");
        if (token != null && !token.isBlank()) {
            return token;
        }
        return "";
    }

    private static void log(String msg) {
        if (!VERBOSE) {
            return;
        }
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    enum ProviderMode {
        DASHSCOPE("dashscope"),
        OLLAMA("ollama"),
        DASHSCOPE_COMPAT("dashscope-compatible");

        final String id;

        ProviderMode(String id) {
            this.id = id;
        }

        static ProviderMode parse(String raw) {
            String v = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
            return switch (v) {
                case "dashscope" -> DASHSCOPE;
                case "dashscope-compatible", "dashscope_compatible", "dashscope-compat", "compatible", "openai-compatible" -> DASHSCOPE_COMPAT;
                default -> OLLAMA;
            };
        }
    }

    @SpringBootApplication
    static class App {}
}
