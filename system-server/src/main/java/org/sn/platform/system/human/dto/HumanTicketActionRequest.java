package org.sn.platform.system.human.dto;

import jakarta.validation.constraints.NotBlank;

public record HumanTicketActionRequest(
        @NotBlank String advisorName
) {
}
