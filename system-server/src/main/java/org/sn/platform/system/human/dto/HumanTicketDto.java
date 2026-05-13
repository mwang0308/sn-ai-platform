package org.sn.platform.system.human.dto;
import java.time.LocalDateTime;

public record HumanTicketDto(
        String ticketId,
        String conversationId,
        String userId,
        String question,
        HumanTicketStatus status,
        String advisorName,
        LocalDateTime createdAt,
        LocalDateTime acceptedAt,
        LocalDateTime closedAt
) {
}
