package org.sn.demo.agent.config;

import java.util.HashMap;
import java.util.Map;

public final class OllamaSpringAiProperties {

    private OllamaSpringAiProperties() {}

    public static Map<String, Object> build(String ollamaBaseUrl, String ollamaModel, double temperature, String mcpServerUrl) {
        Map<String, Object> p = new HashMap<>();
        p.put("spring.main.banner-mode", "off");
        p.put("logging.level.root", "WARN");
        p.put("logging.level.org.springframework.ai", "WARN");
        p.put("spring.ai.openai.base-url", normalizeOpenAiBaseUrl(ollamaBaseUrl));
        p.put("spring.ai.openai.api-key", "ollama");
        p.put("spring.ai.openai.chat.options.model", ollamaModel);
        p.put("spring.ai.openai.chat.options.temperature", String.valueOf(temperature));
        p.put("spring.ai.mcp.client.enabled", "true");
        p.put("spring.ai.mcp.client.type", "SYNC");
        p.put("spring.ai.mcp.client.name", "open-manus-style-react-agent");
        p.put("spring.ai.mcp.client.version", "1.0.0");
        p.put("spring.ai.mcp.client.sse.connections.demo-server.url", mcpServerUrl);
        p.put("spring.ai.mcp.client.sse.connections.demo-server.sse-endpoint", "/sse");
        p.put("spring.ai.mcp.client.sse.connections.demo-server.message-endpoint", "/mcp/messages");
        p.put("spring.autoconfigure.exclude", String.join(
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
        return p;
    }

    public static String normalizeOpenAiBaseUrl(String raw) {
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
}
