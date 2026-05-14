package org.sn.platform.chat.gateway.ws;

import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
import org.sn.platform.chat.gateway.core.ChatSessionStatus;
import org.sn.platform.chat.gateway.internal.agent.IntentType;
import org.sn.platform.chat.gateway.internal.agent.NextAction;
import org.sn.platform.chat.gateway.internal.agent.RouteResult;
import org.sn.platform.chat.gateway.persistence.ConversationLogService;
import org.sn.platform.chat.gateway.push.WsBroadcaster;
import org.sn.platform.chat.gateway.web.dto.ChatSendRequest;
import org.sn.platform.chat.gateway.web.dto.ChatSendResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

@Component
public class ChatWebSocketRouter {

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketRouter.class);

    private final ChatSessionRegistry registry;
    private final ChatOrchestrator orchestrator;
    private final WsBroadcaster broadcaster;
    private final ConversationLogService conversationLogService;
    private final AnswerStreamForwarder answerStreamForwarder;

    public ChatWebSocketRouter(
            ChatSessionRegistry registry,
            ChatOrchestrator orchestrator,
            WsBroadcaster broadcaster,
            ConversationLogService conversationLogService,
            AnswerStreamForwarder answerStreamForwarder
    ) {
        this.registry = registry;
        this.orchestrator = orchestrator;
        this.broadcaster = broadcaster;
        this.conversationLogService = conversationLogService;
        this.answerStreamForwarder = answerStreamForwarder;
    }

    public void route(WebSocketSession session, WsInboundMessage inbound, String conversationId, WsRole role) {
        if (role == WsRole.ADVISOR) {
            bridgeAdvisorMessage(session, inbound, conversationId);
            return;
        }
        if (shouldBridgeToAdvisor(conversationId)) {
            bridgeUserMessage(session, inbound, conversationId);
            return;
        }
        routeToAgent(session, conversationId, inbound);
    }

    private void bridgeAdvisorMessage(WebSocketSession session, WsInboundMessage inbound, String conversationId) {
        String advisorName = sessionAttribute(session, ChatWebSocketHandler.ATTR_ADVISOR_NAME, "advisor");
        orchestrator.markInHuman(conversationId);
        conversationLogService.appendMessage(conversationId, "ADVISOR", advisorName, inbound.content(), "HUMAN_HANDOFF", null, 1.0);
        broadcaster.toUsers(conversationId, WsMessages.chat(
                conversationId, WsRole.ADVISOR, advisorName, inbound.content(), "HUMAN_HANDOFF", null, null, 1.0, List.of(), Map.of()
        ));
    }

    private boolean shouldBridgeToAdvisor(String conversationId) {
        ChatSessionStatus status = orchestrator.getStatus(conversationId);
        return status == ChatSessionStatus.WAITING_HUMAN
                || status == ChatSessionStatus.IN_HUMAN
                || registry.hasAdvisor(conversationId);
    }

    private void bridgeUserMessage(WebSocketSession session, WsInboundMessage inbound, String conversationId) {
        String userId = sessionAttribute(session, ChatWebSocketHandler.ATTR_USER_ID, "user");
        if (!registry.hasAdvisor(conversationId)) {
            broadcaster.toUsers(conversationId, WsMessages.system(conversationId, WsRole.USER, "waiting for advisor"));
            return;
        }
        conversationLogService.appendMessage(conversationId, "USER", userId, inbound.content(), "HUMAN_HANDOFF", null, 1.0);
        broadcaster.toAdvisors(conversationId, WsMessages.chat(
                conversationId, WsRole.USER, userId, inbound.content(), "HUMAN_HANDOFF", null, null, 1.0, List.of(), Map.of()
        ));
    }

    private void routeToAgent(WebSocketSession session, String conversationId, WsInboundMessage inbound) {
        ChatSendRequest request = toChatRequest(session, conversationId, inbound);
        if (isUserTextMessage(inbound)) {
            RouteResult route = orchestrator.routeAfterPersistingUserInput(request);
            if (canStream(route)) {
                echoUserMessage(conversationId, inbound, route.intent().name(), route.confidence());
                answerStreamForwarder.forward(conversationId, request, route);
                return;
            }
            sendAgentResponse(conversationId, inbound, orchestrator.handleAfterUserInputPersisted(request));
            return;
        }
        sendAgentResponse(conversationId, inbound, orchestrator.handle(request));
    }

    private ChatSendRequest toChatRequest(WebSocketSession session, String conversationId, WsInboundMessage inbound) {
        boolean form = inbound.type() == WsMessageType.SLOT_SUBMIT;
        return new ChatSendRequest(
                conversationId,
                sessionAttribute(session, ChatWebSocketHandler.ATTR_USER_ID, "u-unknown"),
                inbound.knowledgeBaseId(),
                inbound.traceId(),
                form ? "form" : "text",
                form ? null : inbound.content(),
                inbound.slotValues(),
                inbound.forceHuman()
        );
    }

    private boolean isUserTextMessage(WsInboundMessage inbound) {
        return inbound.type() == WsMessageType.CHAT
                && !inbound.forceHuman()
                && inbound.content() != null
                && !inbound.content().isBlank();
    }

    private boolean canStream(RouteResult route) {
        return route != null
                && route.intent() == IntentType.GENERAL_QA
                && (route.nextAction() == null || route.nextAction() == NextAction.ANSWER_WITH_RAG);
    }

    private void sendAgentResponse(String conversationId, WsInboundMessage inbound, ChatSendResponse response) {
        if (inbound.type() == WsMessageType.CHAT) {
            echoUserMessage(conversationId, inbound, response.intent(), response.confidence());
        }
        broadcaster.toUsers(conversationId, WsMessages.chat(
                conversationId,
                WsRole.USER,
                "AI",
                response.message(),
                response.intent(),
                response.answerMode(),
                response.ticketId(),
                response.confidence(),
                response.sources(),
                response.interaction()
        ));
        if (response.requiredSlots() != null && !response.requiredSlots().isEmpty()) {
            Map<String, Object> payload = response.interaction() == null ? Map.of("requiredSlots", response.requiredSlots()) : response.interaction();
            broadcaster.toUsers(conversationId, WsMessages.formRequest(
                    conversationId,
                    "请补齐表单后继续流程",
                    response.intent(),
                    response.ticketId(),
                    response.confidence(),
                    payload
            ));
        }
        if ("HUMAN_HANDOFF".equalsIgnoreCase(response.intent())) {
            broadcaster.toAdvisors(conversationId, WsMessages.system(
                    conversationId,
                    WsRole.ADVISOR,
                    "new ticket: " + (response.ticketId() == null ? "-" : response.ticketId())
            ));
        }
    }

    private void echoUserMessage(String conversationId, WsInboundMessage inbound, String intent, double confidence) {
        if (inbound.content() == null || inbound.content().isBlank()) {
            return;
        }
        broadcaster.toUsers(conversationId, WsMessages.chat(
                conversationId, WsRole.USER, "用户", inbound.content(), intent, null, null, confidence, List.of(), Map.of()
        ));
    }

    private static String sessionAttribute(WebSocketSession session, String key, String fallback) {
        Object value = session.getAttributes().get(key);
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    @SuppressWarnings("unused")
    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        return value.length() <= maxLen ? value : value.substring(0, maxLen) + "...";
    }
}
