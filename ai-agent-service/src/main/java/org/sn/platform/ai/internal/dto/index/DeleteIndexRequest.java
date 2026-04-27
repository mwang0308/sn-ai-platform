package org.sn.platform.ai.internal.dto.index;

import jakarta.validation.constraints.NotBlank;

public record DeleteIndexRequest(
        @NotBlank String documentId
) {
}
