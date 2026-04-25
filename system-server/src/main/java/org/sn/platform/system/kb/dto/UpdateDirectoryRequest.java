package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;

public record UpdateDirectoryRequest(
        @NotBlank String name,
        String description
) {
}
