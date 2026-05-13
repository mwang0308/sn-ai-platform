package org.sn.platform.chat.gateway.internal.system;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class SystemServerClient {

    private static final Logger log = LoggerFactory.getLogger(SystemServerClient.class);

    private final SystemServerFeignClient feignClient;

    public SystemServerClient(SystemServerFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    public HumanTicketDto createHumanTicket(CreateHumanTicketRequest request) {
        log.info("[SystemServerClient] 创建人工工单 conversationId={} userId={} question={}",
                request.conversationId(), request.userId(), trim(request.question(), 200));
        HumanTicketDto ticket = feignClient.createHumanTicket(request);
        log.info("[SystemServerClient] 人工工单创建完成 ticketId={} conversationId={} status={}",
                ticket == null ? null : ticket.ticketId(), ticket == null ? null : ticket.conversationId(), ticket == null ? null : ticket.status());
        return ticket;
    }

    public HumanTicketDto acceptHumanTicket(String ticketId, String advisorName) {
        log.info("[SystemServerClient] 顾问接单 ticketId={} advisorName={}", ticketId, advisorName);
        HumanTicketDto ticket = feignClient.acceptHumanTicket(ticketId, new HumanTicketActionRequest(advisorName));
        log.info("[SystemServerClient] 顾问接单完成 ticketId={} conversationId={} status={}",
                ticket == null ? null : ticket.ticketId(), ticket == null ? null : ticket.conversationId(), ticket == null ? null : ticket.status());
        return ticket;
    }

    public HumanTicketDto closeHumanTicket(String ticketId, String advisorName) {
        log.info("[SystemServerClient] 顾问结单 ticketId={} advisorName={}", ticketId, advisorName);
        HumanTicketDto ticket = feignClient.closeHumanTicket(ticketId, new HumanTicketActionRequest(advisorName));
        log.info("[SystemServerClient] 顾问结单完成 ticketId={} conversationId={} status={}",
                ticket == null ? null : ticket.ticketId(), ticket == null ? null : ticket.conversationId(), ticket == null ? null : ticket.status());
        return ticket;
    }

    public void recordHotword(HotwordRecordRequest request) {
        log.info("[SystemServerClient] 记录热词 question={} directoryId={}", trim(request.question(), 120), request.directoryId());
        feignClient.recordHotword(request);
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
