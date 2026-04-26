package org.sn.demo.toy;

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
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Spring AI + Tool Calling 学习示例：兼容
 * - Alibaba DashScope（通过 spring-ai-alibaba-starter-dashscope）
 * - Ollama（通过 OpenAI-compatible 接口 + spring-ai-starter-model-openai）
 * - DashScope compatible-mode（可选：通过 OpenAI-compatible 接口）
 */
public final class SpringAiAlibabaToy {

    private static final String DEFAULT_DASHSCOPE_MODEL = "qwen-plus";
    private static final String DEFAULT_OLLAMA_BASE_URL = "http://192.168.0.104:11434/v1";
    private static final String DEFAULT_OLLAMA_MODEL = "gpt-oss:20b-32k";
    private static final String DEFAULT_DASHSCOPE_COMPAT_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1";
    private static final boolean VERBOSE = true;

    private SpringAiAlibabaToy() {}

    public static void main(String[] args) {
        run();
    }

    public static void run() {
        Properties cfg = loadToyProperties();

        String provider = cfg.getProperty("toy.provider", "dashscope").trim();
        String prompt = cfg.getProperty("toy.prompt", "请结合今天日期，帮我写一个项目复盘会通知。如果需要日期或模板，请调用工具。").trim();

        ProviderMode mode = ProviderMode.parse(provider);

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
        double dashscopeCompatTemperature = parseDouble(cfg.getProperty("toy.dashscope.compat.temperature", "0.2"), 0.2);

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

        log("开始执行 Spring AI Toy；provider=" + mode.id + "；baseUrl=" + baseUrlForLog + "；model=" + modelForLog
                + (mode == ProviderMode.OLLAMA ? "；temperature=" + ollamaTemperature : ""));
        log("用户问题：\n" + prompt);

        try {
            String answer = springAiChat(mode, dashscopeApiKey, dashscopeModel, ollamaBaseUrl, ollamaModel, ollamaTemperature,
                    dashscopeCompatBaseUrl, dashscopeCompatModel, dashscopeCompatTemperature, prompt);
            log("最终回答：\n" + answer);
        } catch (Exception e) {
            log("执行异常：" + e.getClass().getSimpleName() + "：" + e.getMessage());
            e.printStackTrace(System.out);
        }
    }

    public static String springAiChat(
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
        log("启动最小 Spring 上下文");

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(SpringAiAlibabaToyApp.class)
                .web(WebApplicationType.NONE)
                .properties(buildProperties(mode, dashscopeApiKey, dashscopeModel, ollamaBaseUrl, ollamaModel, ollamaTemperature,
                        dashscopeCompatBaseUrl, dashscopeCompatModel, dashscopeCompatTemperature))
                .run()) {

            ChatModel chatModel = context.getBean(ChatModel.class);
            log("已获取 ChatModel Bean：" + chatModel.getClass().getName());

            ChatClient chatClient = ChatClient.builder(chatModel).build();
            log("开始调用 chatClient.prompt().tools(...).call()");

            String answer = chatClient.prompt()
                    .system("你是一个简洁、可靠的企业助手，回答请使用中文。")
                    .user(userText)
                    // model name is already supplied via Spring properties; keep options minimal.
                    .options(ChatOptions.builder().build())
                    .tools(new Tools())
                    .call()
                    .content();

            return answer == null ? "" : answer;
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
                // Keep Alibaba DashScope auto-config from failing fast when no DashScope key is provided.
                excludeDashscopeAutoConfigurations(p);
                // Use OpenAI starter against Ollama's OpenAI-compatible endpoint.
                p.put("spring.ai.openai.base-url", normalizeOpenAiBaseUrl(ollamaBaseUrl));
                p.put("spring.ai.openai.api-key", "ollama");
                p.put("spring.ai.openai.chat.options.model", ollamaModel);
                p.put("spring.ai.openai.chat.options.temperature", String.valueOf(ollamaTemperature));
            }
            case DASHSCOPE_COMPAT -> {
                // Using OpenAI-compatible; no need to initialize DashScope native autoconfig.
                excludeDashscopeAutoConfigurations(p);
                // Use OpenAI starter against DashScope compatible-mode endpoint.
                p.put("spring.ai.openai.base-url", normalizeOpenAiBaseUrl(dashscopeCompatBaseUrl));
                p.put("spring.ai.openai.api-key", dashscopeApiKey);
                p.put("spring.ai.openai.chat.options.model", dashscopeCompatModel);
                p.put("spring.ai.openai.chat.options.temperature", String.valueOf(dashscopeCompatTemperature));
            }
        }

        return p;
    }

    private static void excludeDashscopeAutoConfigurations(Map<String, Object> p) {
        // The DashScope starter includes extra auto-configurations (e.g., Agent) that require an API key during startup.
        // When we are not in dashscope mode, exclude them to avoid failing context initialization.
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

    static final class Tools {

        @Tool(description = "获取今天的日期，格式为 yyyy-MM-dd")
        String today() {
            String value = java.time.LocalDate.now().toString();
            log("工具日志：调用 today，返回：" + value);
            return value;
        }

        @Tool(description = "生成会议通知模板")
        String createMeetingNotice(String topic, String time, String participants) {
            String value = "会议通知：请" + participants + "于" + time + "参加“" + topic + "”会议，请准时参加。";
            log("工具日志：调用 createMeetingNotice，topic=" + topic + "，time=" + time + "，participants=" + participants);
            return value;
        }
    }

    private static void log(String msg) {
        if (!VERBOSE) {
            return;
        }
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    private static Properties loadToyProperties() {
        Properties p = new Properties();
        try (InputStream in = SpringAiAlibabaToy.class.getClassLoader().getResourceAsStream("toy.properties")) {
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

    private static String firstNonBlank(String a, String b) {
        if (!isBlank(a)) {
            return a.trim();
        }
        if (!isBlank(b)) {
            return b.trim();
        }
        return "";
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

    private static String mask(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return "(empty)";
        }
        String s = apiKey.trim();
        if (s.length() <= 6) {
            return "***";
        }
        return s.substring(0, 3) + "..." + s.substring(s.length() - 2);
    }

    private static String loadAliyunToken() {
        String token = System.getenv("aliyun_token");
        if (token != null && !token.isBlank()) {
            return token;
        }

        String os = System.getProperty("os.name", "");
        if (!os.toLowerCase().contains("win")) {
            return "";
        }

        String machineValue = readWindowsEnv("Machine");
        if (!machineValue.isBlank()) {
            log("当前进程未读取到环境变量，已从 Windows 系统变量兜底读取 aliyun_token");
            return machineValue;
        }

        String userValue = readWindowsEnv("User");
        if (!userValue.isBlank()) {
            log("当前进程未读取到环境变量，已从 Windows 用户变量兜底读取 aliyun_token");
            return userValue;
        }

        return "";
    }

    private static String readWindowsEnv(String target) {
        try {
            Process process = new ProcessBuilder(
                    "powershell",
                    "-NoProfile",
                    "-Command",
                    "[Environment]::GetEnvironmentVariable('aliyun_token','" + target + "')")
                    .redirectErrorStream(true)
                    .start();
            byte[] bytes = process.getInputStream().readAllBytes();
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                return "";
            }
            return new String(bytes).trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    @SpringBootApplication
    static class SpringAiAlibabaToyApp {}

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
                case "ollama" -> OLLAMA;
                case "dashscope-compatible", "dashscope_compatible", "dashscope-compat", "compatible", "openai-compatible" -> DASHSCOPE_COMPAT;
                default -> DASHSCOPE;
            };
        }
    }
}
