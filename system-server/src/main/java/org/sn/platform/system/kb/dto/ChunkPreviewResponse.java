package org.sn.platform.system.kb.dto;

import java.util.List;
import java.util.Map;

/**
 * 分片预览响应。
 *
 * @param documentId 文档ID
 * @param chunkingMode 当前分片方式
 * @param frontIndexType 当前前索引方式
 * @param fileRetrievalMode 当前文件管理检索方式
 * @param config 实际生效配置，支持数值和文本型参数
 * @param previews 预览块列表
 * @param totalChunks 完整分片数量
 */
public record ChunkPreviewResponse(
        String documentId,
        ChunkingMode chunkingMode,
        ChunkRuleType frontIndexType,
        FileRetrievalMode fileRetrievalMode,
        Map<String, Object> config,
        List<PreviewBlockDto> previews,
        int totalChunks
) {
}
