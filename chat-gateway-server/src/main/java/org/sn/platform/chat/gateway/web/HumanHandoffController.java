package org.sn.platform.chat.gateway.web;

import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
import org.sn.platform.chat.gateway.internal.system.HumanTicketDto;
import org.sn.platform.chat.gateway.internal.system.SystemServerClient;
import org.sn.platform.chat.gateway.push.SseEmitterRegistry;
import org.sn.platform.chat.gateway.push.WsBroadcaster;
import org.sn.platform.chat.gateway.persistence.ConversationLogService;
import org.sn.platform.chat.gateway.web.dto.ChatSendResponse;
import org.sn.platform.chat.gateway.web.dto.HumanTicketActionRequest;
import org.sn.platform.chat.gateway.ws.WsMessageType;
import org.sn.platform.chat.gateway.ws.WsOutboundMessage;
import org.sn.platform.chat.gateway.ws.WsRole;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 转人工流程的“网关侧控制面”：
 * <p>
 * system-server 负责工单数据与顾问管理；网关负责连接管理与桥接。
 * 因此当顾问接单/结单时，建议通过网关调用（由网关代理 system-server），以便网关同步更新会话状态并通知前端。
 */
@RestController
@RequestMapping("/api/gateway/human")
public class HumanHandoffController {

    private static final Logger log = LoggerFactory.getLogger(HumanHandoffController.class);

    private final SystemServerClient systemServerClient;
    private final ChatOrchestrator orchestrator;
    private final WsBroadcaster wsBroadcaster;
    private final SseEmitterRegistry sseEmitterRegistry;
    private final ConversationLogService conversationLogService;

    public HumanHandoffController(
            SystemServerClient systemServerClient,
            ChatOrchestrator orchestrator,
            WsBroadcaster wsBroadcaster,
            SseEmitterRegistry sseEmitterRegistry,
            ConversationLogService conversationLogService
    ) {
        this.systemServerClient = systemServerClient;
        this.orchestrator = orchestrator;
        this.wsBroadcaster = wsBroadcaster;
        this.sseEmitterRegistry = sseEmitterRegistry;
        this.conversationLogService = conversationLogService;
    }

    @PostMapping("/tickets/{ticketId}/accept")
    public HumanTicketDto accept(@PathVariable String ticketId, @Valid @RequestBody HumanTicketActionRequest request) {
        log.info("[HumanHandoffController] 接单请求 ticketId={} advisorName={}", ticketId, request.advisorName());
        HumanTicketDto ticket = systemServerClient.acceptHumanTicket(ticketId, request.advisorName());
        if (ticket != null && ticket.conversationId() != null) {
            orchestrator.markInHuman(ticket.conversationId());
            notifySession(ticket.conversationId(), "顾问已接单，已进入人工会话。");
        }
        log.info("[HumanHandoffController] 接单完成 ticketId={} conversationId={} status={}", ticketId,
                ticket == null ? null : ticket.conversationId(), ticket == null ? null : ticket.status());
        return ticket;
    }

    @PostMapping("/tickets/{ticketId}/close")
    public HumanTicketDto close(@PathVariable String ticketId, @Valid @RequestBody HumanTicketActionRequest request) {
        log.info("[HumanHandoffController] 结单请求 ticketId={} advisorName={}", ticketId, request.advisorName());
        HumanTicketDto ticket = systemServerClient.closeHumanTicket(ticketId, request.advisorName());
        if (ticket != null && ticket.conversationId() != null) {
            orchestrator.markActive(ticket.conversationId());
            notifySession(ticket.conversationId(), "工单已结单，会话已结束（后续提问将重新由 AI 处理）。");
        }
        log.info("[HumanHandoffController] 结单完成 ticketId={} conversationId={} status={}", ticketId,
                ticket == null ? null : ticket.conversationId(), ticket == null ? null : ticket.status());
        return ticket;
    }

    private void notifySession(String conversationId, String text) {
        log.info("[HumanHandoffController] 推送人工会话通知 conversationId={} text={}", conversationId, text);
        conversationLogService.appendMessage(conversationId, "SYSTEM", "system", text, "HUMAN_HANDOFF", null, 1.0);
        WsOutboundMessage wsMsg = new WsOutboundMessage(
                WsMessageType.SYSTEM,
                conversationId,
                WsRole.ADVISOR,
                "system",
                text,
                "HUMAN_HANDOFF",
                null,
                null,
                1.0,
                List.of(),
                java.util.Map.of(),
                Instant.now()
        );
        wsBroadcaster.toUsers(conversationId, wsMsg);

        ChatSendResponse ssePayload = new ChatSendResponse(
                conversationId,
                "HUMAN_HANDOFF",
                text,
                List.of(),
                null,
                null,
                1.0,
                List.of(),
                java.util.Map.of()
        );
        sseEmitterRegistry.send(conversationId, "chat", ssePayload);
    }
}
