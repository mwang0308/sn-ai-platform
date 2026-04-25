package org.sn.platform.system.human.service.impl;

import org.sn.platform.system.human.dto.CreateHumanTicketRequest;
import org.sn.platform.system.human.dto.HumanTicketDto;
import org.sn.platform.system.human.dto.HumanTicketStatus;
import org.sn.platform.system.human.service.HumanTicketService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Service;

@Service
public class InMemoryHumanTicketService implements HumanTicketService {

    private final CopyOnWriteArrayList<HumanTicketDto> tickets = new CopyOnWriteArrayList<>(
            List.of(
                    new HumanTicketDto(
                            "ticket-001",
                            "session-301",
                            "u-10001",
                            "报账审批卡住了，想转人工处理。",
                            HumanTicketStatus.WAITING_HUMAN,
                            null,
                            LocalDateTime.now().minusMinutes(25),
                            null,
                            null
                    ),
                    new HumanTicketDto(
                            "ticket-002",
                            "session-302",
                            "u-10012",
                            "制度解读不清楚，需要顾问解释。",
                            HumanTicketStatus.IN_PROGRESS,
                            "王顾问",
                            LocalDateTime.now().minusMinutes(40),
                            LocalDateTime.now().minusMinutes(34),
                            null
                    )
            )
    );

    @Override
    public List<HumanTicketDto> listTickets() {
        return List.copyOf(tickets);
    }

    @Override
    public HumanTicketDto createTicket(CreateHumanTicketRequest request) {
        HumanTicketDto ticket = new HumanTicketDto(
                "ticket-" + UUID.randomUUID().toString().substring(0, 8),
                request.sessionId(),
                request.userId(),
                request.question(),
                HumanTicketStatus.WAITING_HUMAN,
                null,
                LocalDateTime.now(),
                null,
                null
        );
        tickets.add(0, ticket);
        return ticket;
    }

    @Override
    public HumanTicketDto acceptTicket(String ticketId, String advisorName) {
        for (int i = 0; i < tickets.size(); i++) {
            HumanTicketDto ticket = tickets.get(i);
            if (ticket.ticketId().equals(ticketId)) {
                HumanTicketDto updated = new HumanTicketDto(
                        ticket.ticketId(),
                        ticket.sessionId(),
                        ticket.userId(),
                        ticket.question(),
                        HumanTicketStatus.IN_PROGRESS,
                        advisorName,
                        ticket.createdAt(),
                        LocalDateTime.now(),
                        null
                );
                tickets.set(i, updated);
                return updated;
            }
        }
        throw new IllegalArgumentException("Ticket not found: " + ticketId);
    }

    @Override
    public HumanTicketDto closeTicket(String ticketId, String advisorName) {
        for (int i = 0; i < tickets.size(); i++) {
            HumanTicketDto ticket = tickets.get(i);
            if (ticket.ticketId().equals(ticketId)) {
                String finalAdvisor = (ticket.advisorName() == null || ticket.advisorName().isBlank())
                        ? advisorName
                        : ticket.advisorName();
                HumanTicketDto updated = new HumanTicketDto(
                        ticket.ticketId(),
                        ticket.sessionId(),
                        ticket.userId(),
                        ticket.question(),
                        HumanTicketStatus.CLOSED,
                        finalAdvisor,
                        ticket.createdAt(),
                        ticket.acceptedAt(),
                        LocalDateTime.now()
                );
                tickets.set(i, updated);
                return updated;
            }
        }
        throw new IllegalArgumentException("Ticket not found: " + ticketId);
    }
}
