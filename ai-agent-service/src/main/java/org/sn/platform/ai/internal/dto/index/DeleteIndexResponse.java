package org.sn.platform.ai.internal.dto.index;

public record DeleteIndexResponse(
        int deletedCount,
        String status
) {
}
