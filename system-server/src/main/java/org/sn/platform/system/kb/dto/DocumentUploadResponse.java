package org.sn.platform.system.kb.dto;

import java.util.List;

public record DocumentUploadResponse(
        String documentId,
        String directoryId,
        String fileName,
        List<PreviewBlockDto> segments
) {
}
