package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;

public record DocumentUploadRequest(
        @NotBlank String directoryId,
        @NotBlank String fileName
) {
}
