package org.sn.platform.system.human.controller;

import org.sn.platform.system.human.dto.CreateHumanTicketRequest;
import org.sn.platform.system.human.dto.HumanTicketActionRequest;
import org.sn.platform.system.human.dto.HumanTicketDto;
import org.sn.platform.system.human.service.HumanTicketService;
import jakarta.validation.Valid;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(HumanTicketController.class);

    private final HumanTicketService humanTicketService;

    public HumanTicketController(HumanTicketService humanTicketService) {
        this.humanTicketService = humanTicketService;
    }

    @GetMapping
    public List<HumanTicketDto> listTickets() {
        log.info("[HumanTicketController] 查询人工工单列表");
        return humanTicketService.listTickets();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HumanTicketDto createTicket(@Valid @RequestBody CreateHumanTicketRequest request) {
        log.info("[HumanTicketController] 创建人工工单 conversationId={} userId={} question={}",
                request.conversationId(), request.userId(), trim(request.question(), 200));
        return humanTicketService.createTicket(request);
    }

    @PostMapping("/{ticketId}/accept")
    public HumanTicketDto acceptTicket(
            @PathVariable String ticketId,
            @Valid @RequestBody HumanTicketActionRequest request
    ) {
        log.info("[HumanTicketController] 接单 ticketId={} advisorName={}", ticketId, request.advisorName());
        return humanTicketService.acceptTicket(ticketId, request.advisorName());
    }

    @PostMapping("/{ticketId}/close")
    public HumanTicketDto closeTicket(
            @PathVariable String ticketId,
            @Valid @RequestBody HumanTicketActionRequest request
    ) {
        log.info("[HumanTicketController] 结单 ticketId={} advisorName={}", ticketId, request.advisorName());
        return humanTicketService.closeTicket(ticketId, request.advisorName());
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }
}
