package org.sn.platform.system.kb.dto;

import java.time.Instant;
import java.util.Map;

/**
 * 文档详情/列表对象。
 *
 * @param documentId 文档ID
 * @param directoryId 所属目录ID
 * @param fileName 文件名
 * @param fileFetchUrl 文件下载地址
 * @param status 文档状态，例如 SAVED、PUBLISHING、PUBLISHED
 * @param chunkRuleType 兼容旧字段，历史口径里的分片/前索引类型
 * @param chunkingMode 当前分片方式
 * @param frontIndexType 当前前索引方式
 * @param fileRetrievalMode 当前文件管理检索方式
 * @param chunkConfig 当前配置，支持数值和文本型参数
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
public record DocumentDto(
        String documentId,
        String directoryId,
        String fileName,
        String fileFetchUrl,
        String status,
        String chunkRuleType,
        String chunkingMode,
        String frontIndexType,
        String fileRetrievalMode,
        Map<String, Object> chunkConfig,
        Instant createdAt,
        Instant updatedAt
) {
}
