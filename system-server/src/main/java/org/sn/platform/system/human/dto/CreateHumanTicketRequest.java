package org.sn.platform.system.human.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateHumanTicketRequest(
        @NotBlank String sessionId,
        @NotBlank String userId,
        @NotBlank String question
) {
}
