package org.sn.platform.system.human.dto;
import jakarta.validation.constraints.NotBlank;

public record CreateHumanTicketRequest(
        @NotBlank String conversationId,
        @NotBlank String userId,
        @NotBlank String question
) {
}
