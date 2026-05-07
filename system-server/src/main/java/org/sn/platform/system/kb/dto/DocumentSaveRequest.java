package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 文档保存请求。
 * <p>
 * 保存时会固化三层配置：
 * 1. 分片方式
 * 2. 前索引方式
 * 3. 文件管理检索方式
 */
public record DocumentSaveRequest(
        /** 文档ID。 */
        @NotBlank String documentId,
        /** 所属目录ID。 */
        @NotBlank String directoryId,
        /** 文件名。 */
        @NotBlank String fileName,
        /** 文档分片方式。 */
        @NotNull ChunkingMode chunkingMode,
        /** 前索引方式。 */
        @NotNull ChunkRuleType frontIndexType,
        /** 文件管理检索方式。 */
        @NotNull FileRetrievalMode fileRetrievalMode,
        /** 分片与前索引相关配置，支持数值和文本型参数。 */
        Map<String, Object> config
) {
}
