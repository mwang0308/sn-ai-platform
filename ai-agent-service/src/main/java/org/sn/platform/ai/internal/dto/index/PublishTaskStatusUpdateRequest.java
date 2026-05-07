package org.sn.platform.ai.internal.dto.index;

public record PublishTaskStatusUpdateRequest(
        String taskId,
        String documentId,
        String status,
        String message
) {
}
