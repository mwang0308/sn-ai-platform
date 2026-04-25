package org.sn.platform.system.kb.dto;

import java.util.List;

public record RetrievalStrategyDto(
        String strategyCode,
        String name,
        String scope,
        String scopeType,
        String scopeId,
        int recallTopK,
        int candidateTopK,
        int rerankTopN,
        double similarityThreshold,
        boolean enableQueryRewrite,
        boolean enableMultiQuery,
        boolean enableRerank,
        boolean enableCompress,
        String description,
        List<String> tags
) {
}
