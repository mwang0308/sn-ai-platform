package org.sn.platform.ai.internal.dto.index;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 发布任务的索引入库请求（方案文档 14.1 / 15.1）。
 * <p>
 * MVP：先通过内部接口直接把 chunks 推给 ai-agent-service 写入向量库；
 * 后续可以替换为 MQ 消费 publish_task 事件。
 */
public record PublishTaskIndexRequest(
        /** 知识库 ID。 */
        @NotBlank String knowledgeBaseId,
        /** 目录 ID（可选）。 */
        String directoryId,
        /** 文档 ID（可选）。 */
        String documentId,
        /** 文档名称（可选，用作溯源展示）。 */
        String documentName,
        /** 发布版本（可选，用于版本回溯）。 */
        String publishVersion,
        /** chunks 列表。 */
        @Valid @NotEmpty List<IndexChunkDto> chunks
) {
}

