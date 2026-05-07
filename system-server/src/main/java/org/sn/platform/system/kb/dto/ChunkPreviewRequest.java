package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 分片预览请求。
 *
 * @param documentId 文档ID
 * @param chunkingMode 分片方式
 * @param frontIndexType 前索引方式
 * @param fileRetrievalMode 文件管理检索方式
 * @param config 分片及前索引配置，支持数值和文本型参数
 */
public record ChunkPreviewRequest(
        @NotBlank String documentId,
        @NotNull ChunkingMode chunkingMode,
        @NotNull ChunkRuleType frontIndexType,
        @NotNull FileRetrievalMode fileRetrievalMode,
        Map<String, Object> config
) {
}
