package org.sn.platform.chat.gateway.internal.system;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(
        name = "system-server",
        contextId = "systemServerFeignClient",
        url = "${sn.system.base-url}"
)
public interface SystemServerFeignClient {

    @PostMapping("/api/human/tickets")
    HumanTicketDto createHumanTicket(@RequestBody CreateHumanTicketRequest request);

    @PostMapping("/api/human/tickets/{ticketId}/accept")
    HumanTicketDto acceptHumanTicket(@PathVariable("ticketId") String ticketId, @RequestBody HumanTicketActionRequest request);

    @PostMapping("/api/human/tickets/{ticketId}/close")
    HumanTicketDto closeHumanTicket(@PathVariable("ticketId") String ticketId, @RequestBody HumanTicketActionRequest request);

    @PostMapping("/api/kb/hotwords/record")
    void recordHotword(@RequestBody HotwordRecordRequest request);
}

