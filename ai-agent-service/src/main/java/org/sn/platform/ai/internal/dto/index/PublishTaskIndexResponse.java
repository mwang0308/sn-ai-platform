package org.sn.platform.ai.internal.dto.index;

/**
 * 索引入库响应。
 */
public record PublishTaskIndexResponse(
        /** 实际写入向量库的条数。 */
        int indexedCount,
        /** 状态描述：OK / SKIPPED / ERROR 等。 */
        String status
) {
}

