package org.sn.platform.system.kb.dto;

public record LatestSavedDocumentDto(
        String directoryId,
        String documentId,
        String fileName
) {
}

