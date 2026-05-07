package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 文档发布请求。
 * <p>
 * 发布时会把已保存的分片数据和前索引配置一起送入后续索引链路。
 */
public record DocumentPublishRequest(
        /** 文档ID。 */
        @NotBlank String documentId,
        /** 所属目录ID。 */
        @NotBlank String directoryId,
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
