package org.sn.platform.system.human.controller;

import org.sn.platform.system.human.dto.CreateHumanTicketRequest;
import org.sn.platform.system.human.dto.HumanTicketActionRequest;
import org.sn.platform.system.human.dto.HumanTicketDto;
import org.sn.platform.system.human.service.HumanTicketService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/human/tickets")
public class HumanTicketController {

    private final HumanTicketService humanTicketService;

    public HumanTicketController(HumanTicketService humanTicketService) {
        this.humanTicketService = humanTicketService;
    }

    @GetMapping
    public List<HumanTicketDto> listTickets() {
        return humanTicketService.listTickets();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HumanTicketDto createTicket(@Valid @RequestBody CreateHumanTicketRequest request) {
        return humanTicketService.createTicket(request);
    }

    @PostMapping("/{ticketId}/accept")
    public HumanTicketDto acceptTicket(
            @PathVariable String ticketId,
            @Valid @RequestBody HumanTicketActionRequest request
    ) {
        return humanTicketService.acceptTicket(ticketId, request.advisorName());
    }

    @PostMapping("/{ticketId}/close")
    public HumanTicketDto closeTicket(
            @PathVariable String ticketId,
            @Valid @RequestBody HumanTicketActionRequest request
    ) {
        return humanTicketService.closeTicket(ticketId, request.advisorName());
    }
}
