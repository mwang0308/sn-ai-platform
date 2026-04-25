package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 执行循环控制（ReAct 典型需要）。
 * <p>
 * MVP 先提供“硬上限 + 明确 stopReason”，避免死循环。
 */
@ConfigurationProperties(prefix = "sn.agent.loop")
public class AgentLoopProperties {

    /**
     * 最大迭代次数（防死循环）。
     */
    private int maxSteps = 8;

    public int getMaxSteps() {
        return maxSteps;
    }

    public void setMaxSteps(int maxSteps) {
        this.maxSteps = maxSteps;
    }
}

