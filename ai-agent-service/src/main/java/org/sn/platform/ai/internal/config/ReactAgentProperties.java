package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sn.agent.react")
public class ReactAgentProperties {

    /**
     * ReAct Agent 最大迭代次数。
     */
    private int maxSteps = 6;
    /**
     * 单次大模型调用超时时间，避免本地 Ollama 不可用时接口长时间挂起。
     */
    private int llmTimeoutSeconds = 20;

    public int getMaxSteps() {
        return maxSteps;
    }

    public void setMaxSteps(int maxSteps) {
        this.maxSteps = maxSteps;
    }

    public int getLlmTimeoutSeconds() {
        return llmTimeoutSeconds;
    }

    public void setLlmTimeoutSeconds(int llmTimeoutSeconds) {
        this.llmTimeoutSeconds = llmTimeoutSeconds;
    }
}
