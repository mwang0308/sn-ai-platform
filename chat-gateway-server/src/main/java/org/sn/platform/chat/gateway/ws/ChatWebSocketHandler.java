package org.sn.platform.chat.gateway.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
import org.sn.platform.chat.gateway.persistence.ConversationLogService;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    static final String ATTR_CONVERSATION_ID = "sn.conversationId";
    static final String ATTR_ROLE = "sn.role";
    static final String ATTR_USER_ID = "sn.userId";
    static final String ATTR_ADVISOR_NAME = "sn.advisorName";

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);

    private final ObjectMapper objectMapper;
    private final ChatSessionRegistry registry;
    private final ChatOrchestrator orchestrator;
    private final ConversationLogService conversationLogService;
    private final ChatWebSocketRouter router;

    public ChatWebSocketHandler(
            ObjectMapper objectMapper,
            ChatSessionRegistry registry,
            ChatOrchestrator orchestrator,
            ConversationLogService conversationLogService,
            ChatWebSocketRouter router
    ) {
        this.objectMapper = objectMapper;
        this.registry = registry;
        this.orchestrator = orchestrator;
        this.conversationLogService = conversationLogService;
        this.router = router;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Map<String, String> params = parseQueryParams(session.getUri());
        String conversationId = params.getOrDefault("conversationId", "");
        if (conversationId.isBlank()) {
            send(session, WsMessages.system(null, null, "connected (send REGISTER first)"));
            return;
        }
        WsRole role = safeRole(params.getOrDefault("role", "USER"));
        bindSession(
                session,
                conversationId,
                role,
                params.getOrDefault("userId", ""),
                params.getOrDefault("advisorName", "")
        );
        send(session, WsMessages.system(conversationId, role, "connected"));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        WsInboundMessage inbound = readInbound(session, message);
        if (inbound == null) {
            return;
        }
        if (inbound.type() == WsMessageType.REGISTER) {
            register(session, inbound);
            return;
        }
        if (inbound.type() != WsMessageType.CHAT && inbound.type() != WsMessageType.SLOT_SUBMIT) {
            send(session, WsMessages.error("unsupported type"));
            return;
        }

        String conversationId = (String) session.getAttributes().get(ATTR_CONVERSATION_ID);
        WsRole role = (WsRole) session.getAttributes().get(ATTR_ROLE);
        if (conversationId == null || role == null) {
            send(session, WsMessages.error("missing REGISTER"));
            return;
        }
        router.route(session, inbound, conversationId, role);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String conversationId = (String) session.getAttributes().get(ATTR_CONVERSATION_ID);
        WsRole role = (WsRole) session.getAttributes().get(ATTR_ROLE);
        log.info("[ChatWebSocketHandler] WS 连接关闭 webSocketSessionId={} conversationId={} role={} closeStatus={}",
                session.getId(), conversationId, role, status);
        registry.leave(conversationId, role, session);
    }

    private WsInboundMessage readInbound(WebSocketSession session, TextMessage message) {
        try {
            WsInboundMessage inbound = objectMapper.readValue(message.getPayload(), WsInboundMessage.class);
            log.info("[ChatWebSocketHandler] 收到 WS 消息 webSocketSessionId={} type={} conversationId={} role={} content={}",
                    session.getId(), inbound.type(), inbound.conversationId(), inbound.role(), trim(inbound.content(), 200));
            return inbound;
        } catch (Exception ex) {
            log.warn("[ChatWebSocketHandler] WS 消息解析失败 webSocketSessionId={} payload={} error={}",
                    session.getId(), trim(message.getPayload(), 300), ex.getMessage(), ex);
            send(session, WsMessages.error("invalid json"));
            return null;
        }
    }

    private void register(WebSocketSession session, WsInboundMessage inbound) {
        String conversationId = normalizeConversationId(inbound.conversationId());
        WsRole role = inbound.role() == null ? WsRole.USER : inbound.role();
        bindSession(session, conversationId, role, inbound.userId(), inbound.advisorName());
        send(session, WsMessages.system(conversationId, role, "registered"));
    }

    private void bindSession(WebSocketSession session, String conversationId, WsRole role, String userId, String advisorName) {
        session.getAttributes().put(ATTR_CONVERSATION_ID, conversationId);
        session.getAttributes().put(ATTR_ROLE, role);
        if (userId != null && !userId.isBlank()) {
            session.getAttributes().put(ATTR_USER_ID, userId);
        }
        if (advisorName != null && !advisorName.isBlank()) {
            session.getAttributes().put(ATTR_ADVISOR_NAME, advisorName);
        }
        registry.join(conversationId, role, session);
        conversationLogService.ensureSession(conversationId, userId, null, orchestrator.getStatus(conversationId));
        log.info("[ChatWebSocketHandler] WS 绑定会话完成 webSocketSessionId={} conversationId={} role={} userId={} advisorName={}",
                session.getId(), conversationId, role, userId, advisorName);
    }

    private void send(WebSocketSession session, WsOutboundMessage msg) {
        try {
            if (session != null && session.isOpen()) {
                session.sendMessage(new TextMessage(objectMapper.writeValueAsString(msg)));
            }
        } catch (Exception ex) {
            log.warn("[ChatWebSocketHandler] WS 发送失败 webSocketSessionId={} type={} conversationId={} error={}",
                    session == null ? null : session.getId(),
                    msg == null ? null : msg.type(),
                    msg == null ? null : msg.conversationId(),
                    ex.getMessage(),
                    ex);
        }
    }

    private static WsRole safeRole(String role) {
        if (role == null) {
            return WsRole.USER;
        }
        try {
            return WsRole.valueOf(role.trim().toUpperCase());
        } catch (Exception ex) {
            log.warn("[ChatWebSocketHandler] WS role 解析失败 role={}", role, ex);
            return WsRole.USER;
        }
    }

    private static String normalizeConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return "S-" + UUID.randomUUID();
        }
        return conversationId.trim();
    }

    private static Map<String, String> parseQueryParams(URI uri) {
        if (uri == null || uri.getQuery() == null || uri.getQuery().isBlank()) {
            return Map.of();
        }
        Map<String, String> map = new java.util.HashMap<>();
        for (String part : uri.getQuery().split("&")) {
            int idx = part.indexOf('=');
            if (idx > 0) {
                map.put(part.substring(0, idx), part.substring(idx + 1));
            }
        }
        return map;
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        return value.length() <= maxLen ? value : value.substring(0, maxLen) + "...";
    }
}
