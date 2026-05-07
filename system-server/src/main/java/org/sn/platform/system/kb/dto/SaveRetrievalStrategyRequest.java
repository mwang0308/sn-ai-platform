package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 检索策略保存请求。
 * <p>
 * 这里配置的是“查询阶段如何检索”，不是“文档如何分片”。
 */
public record SaveRetrievalStrategyRequest(
        /** 策略编码，要求唯一。 */
        @NotBlank String strategyCode,
        /** 策略名称。 */
        @NotBlank String name,
        /** 主检索方式。 */
        @NotNull RetrievalMode retrievalMode,
        /** 文件管理检索方式，仅 retrievalMode=FILE_MANAGER 时有意义。 */
        FileRetrievalMode fileRetrievalMode,
        /** 作用域类型，例如 GLOBAL、KNOWLEDGE_BASE、DIRECTORY。 */
        @NotBlank String scopeType,
        /** 作用域ID。 */
        String scopeId,
        /** 首轮召回数量。 */
        @Min(1) @Max(100) int recallTopK,
        /** 候选集数量。 */
        @Min(1) @Max(200) int candidateTopK,
        /** 重排后保留数量。 */
        @Min(1) @Max(100) int rerankTopN,
        /** 相似度阈值。 */
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") Double similarityThreshold,
        /** 是否启用查询改写。 */
        boolean enableQueryRewrite,
        /** 是否启用多路查询扩展。 */
        boolean enableMultiQuery,
        /** 是否启用重排。 */
        boolean enableRerank,
        /** 是否启用上下文压缩。 */
        boolean enableCompress,
        /** 策略说明。 */
        String description,
        /** 策略标签。 */
        List<String> tags
) {
}
