package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Router Agent 的“语义分类”配置项。
 * <p>
 * MVP：用 EmbeddingModel 对用户问题做语义相似度分类，低于阈值就回退到 GENERAL_QA。
 */
@ConfigurationProperties(prefix = "sn.agent.router.semantic")
public class RouterSemanticProperties {

    /**
     * 相似度阈值（0~1）。
     * <p>
     * 经验值：0.70~0.80 之间比较合理；越高越不容易触发语义分类（更保守）。
     */
    private double similarityThreshold = 0.72;

    public double getSimilarityThreshold() {
        return similarityThreshold;
    }

    public void setSimilarityThreshold(double similarityThreshold) {
        this.similarityThreshold = similarityThreshold;
    }
}

