package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Router Agent 的“LLM 结构化意图分类”配置项。
 * <p>
 * 说明：为了让 ai-agent-service 不强绑定 Spring AI 的 ChatModel，这里用 OpenAI-compatible HTTP 调用。
 * 你可以接入阿里百炼兼容模式或任意 OpenAI-compatible 服务端。
 */
@ConfigurationProperties(prefix = "sn.agent.router.llm")
public class RouterLlmProperties {

    /**
     * 是否启用 LLM 意图分类。
     * <p>
     * 默认 false，避免本地没有 key 时启动/联调受阻。
     */
    private boolean enabled = false;

    /** OpenAI-compatible base url，例如：https://dashscope.aliyuncs.com/compatible-mode/v1 */
    private String baseUrl;

    /** OpenAI-compatible API key。 */
    private String apiKey;

    /** Chat 模型名，例如：gpt-4o-mini。 */
    private String model = "gpt-4o-mini";

    /**
     * 只有当置信度 >= minConfidence 时才采信 LLM 分类结果。
     * 低于此值则返回 empty，交由 embedding/兜底逻辑处理。
     */
    private double minConfidence = 0.55;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public double getMinConfidence() {
        return minConfidence;
    }

    public void setMinConfidence(double minConfidence) {
        this.minConfidence = minConfidence;
    }
}

