package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateDirectoryRequest(
        @NotBlank String name,
        String description
) {
}
