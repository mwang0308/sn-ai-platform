package org.sn.platform.system.kb.dto;

public record PublishTaskDto(
        String taskId,
        String documentId,
        String documentName,
        String version,
        String status
) {
}
