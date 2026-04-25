package org.sn.platform.system.kb.dto;

public record DocumentPublishResponse(
        String documentId,
        String publishTaskId,
        String publishStatus,
        String message
) {
}
