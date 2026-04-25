package org.sn.platform.chat.gateway.internal.system;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class SystemServerClient {

    private final RestClient restClient;

    public SystemServerClient(@Value("${sn.system.base-url}") String baseUrl, RestClient.Builder builder) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public HumanTicketDto createHumanTicket(CreateHumanTicketRequest request) {
        return restClient.post()
                .uri("/api/human/tickets")
                .body(request)
                .retrieve()
                .body(HumanTicketDto.class);
    }

    public HumanTicketDto acceptHumanTicket(String ticketId, String advisorName) {
        return restClient.post()
                .uri("/api/human/tickets/{ticketId}/accept", ticketId)
                .body(new HumanTicketActionRequest(advisorName))
                .retrieve()
                .body(HumanTicketDto.class);
    }

    public HumanTicketDto closeHumanTicket(String ticketId, String advisorName) {
        return restClient.post()
                .uri("/api/human/tickets/{ticketId}/close", ticketId)
                .body(new HumanTicketActionRequest(advisorName))
                .retrieve()
                .body(HumanTicketDto.class);
    }

    public void recordHotword(HotwordRecordRequest request) {
        restClient.post()
                .uri("/api/kb/hotwords/record")
                .body(request)
                .retrieve()
                .toBodilessEntity();
    }
}
