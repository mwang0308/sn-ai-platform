package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;

public record HotwordRecordRequest(
        @NotBlank String question,
        String directoryId
) {
}
