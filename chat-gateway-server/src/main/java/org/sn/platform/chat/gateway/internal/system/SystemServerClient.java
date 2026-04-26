package org.sn.platform.chat.gateway.internal.system;

import org.springframework.stereotype.Component;

@Component
public class SystemServerClient {

    private final SystemServerFeignClient feignClient;

    public SystemServerClient(SystemServerFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    public HumanTicketDto createHumanTicket(CreateHumanTicketRequest request) {
        return feignClient.createHumanTicket(request);
    }

    public HumanTicketDto acceptHumanTicket(String ticketId, String advisorName) {
        return feignClient.acceptHumanTicket(ticketId, new HumanTicketActionRequest(advisorName));
    }

    public HumanTicketDto closeHumanTicket(String ticketId, String advisorName) {
        return feignClient.closeHumanTicket(ticketId, new HumanTicketActionRequest(advisorName));
    }

    public void recordHotword(HotwordRecordRequest request) {
        feignClient.recordHotword(request);
    }
}
