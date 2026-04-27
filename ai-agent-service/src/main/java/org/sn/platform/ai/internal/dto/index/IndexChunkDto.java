package org.sn.platform.ai.internal.dto.index;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * 索引入库的最小 Chunk 单元：
 * <p>
 * 由 system-server 的“文档发布/分片”产出（或先由 mock 产生），ai-agent-service 负责写入 Milvus。
 */
public record IndexChunkDto(
        /** chunkId：用于后续删除/重建索引。 */
        @NotBlank String chunkId,
        /** chunk 文本：用于 embedding 与检索召回。 */
        @NotBlank String chunkText,
        /** 页码（可选，如 PDF）。 */
        Integer pageNo,
        /** 片段角色：fixed / sentence / parent / child / summary。 */
        String chunkRole,
        /** 父片 ID（父子分片时使用）。 */
        String parentChunkId,
        /** 文档内顺序。 */
        Integer chunkOrder,
        /** 索引入口附加元数据。 */
        Map<String, Object> metadata
) {
}
