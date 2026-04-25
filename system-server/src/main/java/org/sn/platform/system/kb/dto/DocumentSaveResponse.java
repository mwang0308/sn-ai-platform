package org.sn.platform.system.kb.dto;

public record DocumentSaveResponse(
        String documentId,
        String saveStatus,
        String message
) {
}
