package org.sn.platform.system.human.service;

import org.sn.platform.system.human.dto.CreateHumanTicketRequest;
import org.sn.platform.system.human.dto.HumanTicketDto;
import java.util.List;

public interface HumanTicketService {

    List<HumanTicketDto> listTickets();

    HumanTicketDto createTicket(CreateHumanTicketRequest request);

    HumanTicketDto acceptTicket(String ticketId, String advisorName);

    HumanTicketDto closeTicket(String ticketId, String advisorName);
}
