package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record SaveRetrievalStrategyRequest(
        @NotBlank String strategyCode,
        @NotBlank String name,
        @NotBlank String scopeType,
        String scopeId,
        @Min(1) @Max(100) int recallTopK,
        @Min(1) @Max(200) int candidateTopK,
        @Min(1) @Max(100) int rerankTopN,
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") Double similarityThreshold,
        boolean enableQueryRewrite,
        boolean enableMultiQuery,
        boolean enableRerank,
        boolean enableCompress,
        String description,
        List<String> tags
) {
}
