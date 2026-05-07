package org.sn.platform.system.kb.dto;

import java.util.List;

/**
 * 检索策略返回对象。
 *
 * @param strategyCode 策略编码
 * @param name 策略名称
 * @param retrievalMode 主检索方式
 * @param fileRetrievalMode 文件管理检索方式
 * @param scope 作用域展示文案
 * @param scopeType 作用域类型
 * @param scopeId 作用域ID
 * @param recallTopK 首轮召回数量
 * @param candidateTopK 候选集数量
 * @param rerankTopN 重排保留数量
 * @param similarityThreshold 相似度阈值
 * @param enableQueryRewrite 是否启用查询改写
 * @param enableMultiQuery 是否启用多路查询
 * @param enableRerank 是否启用重排
 * @param enableCompress 是否启用压缩
 * @param description 策略说明
 * @param tags 策略标签
 */
public record RetrievalStrategyDto(
        String strategyCode,
        String name,
        String retrievalMode,
        String fileRetrievalMode,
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
