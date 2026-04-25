package org.sn.platform.chat.gateway.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
import org.sn.platform.chat.gateway.core.ChatSessionStatus;
import org.sn.platform.chat.gateway.persistence.ConversationLogService;
import org.sn.platform.chat.gateway.push.WsBroadcaster;
import org.sn.platform.chat.gateway.web.dto.ChatSendRequest;
import org.sn.platform.chat.gateway.web.dto.ChatSendResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final String ATTR_SESSION_ID = "sn.sessionId";
    private static final String ATTR_ROLE = "sn.role";
    private static final String ATTR_USER_ID = "sn.userId";
    private static final String ATTR_ADVISOR_NAME = "sn.advisorName";

    private final ObjectMapper objectMapper;
    private final ChatSessionRegistry registry;
    private final ChatOrchestrator orchestrator;
    private final WsBroadcaster broadcaster;
    private final ConversationLogService conversationLogService;

    public ChatWebSocketHandler(
            ObjectMapper objectMapper,
            ChatSessionRegistry registry,
            ChatOrchestrator orchestrator,
            WsBroadcaster broadcaster,
            ConversationLogService conversationLogService
    ) {
        this.objectMapper = objectMapper;
        this.registry = registry;
        this.orchestrator = orchestrator;
        this.broadcaster = broadcaster;
        this.conversationLogService = conversationLogService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        // 允许用 query 参数直接加入会话，方便前端或调试工具不发 REGISTER 就能连：
        // ws://localhost:8082/ws/chat?sessionId=S-xxx&role=USER&userId=u-001
        // ws://localhost:8082/ws/chat?sessionId=S-xxx&role=ADVISOR&advisorName=admin
        Map<String, String> qp = parseQueryParams(session.getUri());
        String sessionId = qp.getOrDefault("sessionId", "");
        String role = qp.getOrDefault("role", "USER");
        String userId = qp.getOrDefault("userId", "");
        String advisorName = qp.getOrDefault("advisorName", "");

        if (!sessionId.isBlank()) {
            WsRole wsRole = safeRole(role);
            bindSession(session, sessionId, wsRole, userId, advisorName);
            send(session, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    sessionId,
                    wsRole,
                    "system",
                    "connected",
                    null,
                    null,
                    0,
                    List.of(),
                    Instant.now()
            ));
        } else {
            send(session, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    null,
                    null,
                    "system",
                    "connected (send REGISTER first)",
                    null,
                    null,
                    0,
                    List.of(),
                    Instant.now()
            ));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        WsInboundMessage inbound;
        try {
            inbound = objectMapper.readValue(message.getPayload(), WsInboundMessage.class);
        } catch (Exception ex) {
            send(session, error("invalid json"));
            return;
        }

        if (inbound.type() == WsMessageType.REGISTER) {
            // REGISTER：把当前 WS 连接绑定到某个 sessionId，并记录 role（用户/顾问）。
            String sessionId = normalizeSessionId(inbound.sessionId());
            WsRole role = inbound.role() == null ? WsRole.USER : inbound.role();
            bindSession(session, sessionId, role, inbound.userId(), inbound.advisorName());
            send(session, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    sessionId,
                    role,
                    "system",
                    "registered",
                    null,
                    null,
                    0,
                    List.of(),
                    Instant.now()
            ));
            return;
        }

        String sessionId = (String) session.getAttributes().get(ATTR_SESSION_ID);
        WsRole role = (WsRole) session.getAttributes().get(ATTR_ROLE);
        if (sessionId == null || role == null) {
            // 没绑定会话就不处理 CHAT，避免“无会话的消息”在服务端找不到路由。
            send(session, error("missing REGISTER"));
            return;
        }

        if (inbound.type() != WsMessageType.CHAT) {
            send(session, error("unsupported type"));
            return;
        }

        if (role == WsRole.ADVISOR) {
            // 顾问消息：直接桥接发给用户（不走 Agent），并把会话标记为 IN_HUMAN。
            orchestrator.markInHuman(sessionId);
            conversationLogService.appendMessage(sessionId, "ADVISOR",
                    (String) session.getAttributes().getOrDefault(ATTR_ADVISOR_NAME, "advisor"),
                    inbound.content(),
                    "HUMAN_HANDOFF",
                    null,
                    1.0
            );
            broadcaster.toUsers(sessionId, new WsOutboundMessage(
                    WsMessageType.CHAT,
                    sessionId,
                    WsRole.ADVISOR,
                    (String) session.getAttributes().getOrDefault(ATTR_ADVISOR_NAME, "advisor"),
                    inbound.content(),
                    "HUMAN_HANDOFF",
                    null,
                    1.0,
                    List.of(),
                    Instant.now()
            ));
            return;
        }

        // 用户消息：如果处于转人工流程（WAITING_HUMAN/IN_HUMAN）则优先桥接到顾问，否则走 Agent。
        ChatSessionStatus status = orchestrator.getStatus(sessionId);
        if (status == ChatSessionStatus.WAITING_HUMAN || status == ChatSessionStatus.IN_HUMAN || registry.hasAdvisor(sessionId)) {
            // 已经转人工：有顾问就转发给顾问；没有顾问就回复“等待接单”。
            if (registry.hasAdvisor(sessionId)) {
                conversationLogService.appendMessage(sessionId, "USER",
                        (String) session.getAttributes().getOrDefault(ATTR_USER_ID, "user"),
                        inbound.content(),
                        "HUMAN_HANDOFF",
                        null,
                        1.0
                );
                broadcaster.toAdvisors(sessionId, new WsOutboundMessage(
                        WsMessageType.CHAT,
                        sessionId,
                        WsRole.USER,
                        (String) session.getAttributes().getOrDefault(ATTR_USER_ID, "user"),
                        inbound.content(),
                        "HUMAN_HANDOFF",
                        null,
                        1.0,
                        List.of(),
                        Instant.now()
                ));
            } else {
                send(session, new WsOutboundMessage(
                        WsMessageType.SYSTEM,
                        sessionId,
                        WsRole.USER,
                        "system",
                        "waiting for advisor",
                        "HUMAN_HANDOFF",
                        null,
                        1.0,
                        List.of(),
                        Instant.now()
                ));
            }
            return;
        }

        // Agent 路径：复用 REST 的 ChatOrchestrator（路由 -> RAG/转人工/讨论组/报账占位）。
        ChatSendResponse response = orchestrator.handle(new ChatSendRequest(
                sessionId,
                (String) session.getAttributes().getOrDefault(ATTR_USER_ID, "u-unknown"),
                inbound.knowledgeBaseId(),
                inbound.traceId(),
                "text",
                inbound.content(),
                inbound.forceHuman()
        ));

        // 给用户侧回推两条消息：用户自己的 echo + AI 的回复（前端就能直接按时间流式追加）。
        broadcaster.toUsers(sessionId, new WsOutboundMessage(
                WsMessageType.CHAT,
                sessionId,
                WsRole.USER,
                "用户",
                inbound.content(),
                response.intent(),
                response.ticketId(),
                response.confidence(),
                List.of(),
                Instant.now()
        ));
        broadcaster.toUsers(sessionId, new WsOutboundMessage(
                WsMessageType.CHAT,
                sessionId,
                WsRole.USER,
                "AI",
                response.message(),
                response.intent(),
                response.ticketId(),
                response.confidence(),
                response.sources(),
                Instant.now()
        ));

        // 如果本次被路由为转人工，通知顾问侧“有新工单/新会话可以接入”。
        if ("HUMAN_HANDOFF".equalsIgnoreCase(response.intent())) {
            broadcaster.toAdvisors(sessionId, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    sessionId,
                    WsRole.ADVISOR,
                    "system",
                    "new ticket: " + (response.ticketId() == null ? "-" : response.ticketId()),
                    response.intent(),
                    response.ticketId(),
                    response.confidence(),
                    List.of(),
                    Instant.now()
            ));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String sessionId = (String) session.getAttributes().get(ATTR_SESSION_ID);
        WsRole role = (WsRole) session.getAttributes().get(ATTR_ROLE);
        registry.leave(sessionId, role, session);
    }

    private void bindSession(WebSocketSession session, String sessionId, WsRole role, String userId, String advisorName) {
        // 把会话信息挂到 WS Session attributes 上，便于后续每条消息都能找到 sessionId/role。
        session.getAttributes().put(ATTR_SESSION_ID, sessionId);
        session.getAttributes().put(ATTR_ROLE, role);
        if (userId != null && !userId.isBlank()) {
            session.getAttributes().put(ATTR_USER_ID, userId);
        }
        if (advisorName != null && !advisorName.isBlank()) {
            session.getAttributes().put(ATTR_ADVISOR_NAME, advisorName);
        }
        registry.join(sessionId, role, session);
        // 确保会话元信息落库（WS 可能先于 REST 建立）
        conversationLogService.ensureSession(sessionId, userId, null, orchestrator.getStatus(sessionId));
    }

    private void send(WebSocketSession session, WsOutboundMessage msg) {
        try {
            if (!session.isOpen()) {
                return;
            }
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(msg)));
        } catch (Exception ignored) {
            // ignore
        }
    }

    private WsOutboundMessage error(String message) {
        return new WsOutboundMessage(
                WsMessageType.ERROR,
                null,
                null,
                "error",
                message,
                null,
                null,
                0,
                List.of(),
                Instant.now()
        );
    }

    private static WsRole safeRole(String role) {
        if (role == null) {
            return WsRole.USER;
        }
        try {
            return WsRole.valueOf(role.trim().toUpperCase());
        } catch (Exception ignored) {
            return WsRole.USER;
        }
    }

    private static String normalizeSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return "S-" + UUID.randomUUID();
        }
        return sessionId.trim();
    }

    private static Map<String, String> parseQueryParams(URI uri) {
        if (uri == null || uri.getQuery() == null || uri.getQuery().isBlank()) {
            return Map.of();
        }
        String query = uri.getQuery();
        String[] parts = query.split("&");
        Map<String, String> map = new java.util.HashMap<>();
        for (String part : parts) {
            int idx = part.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            String key = part.substring(0, idx);
            String value = part.substring(idx + 1);
            map.put(key, value);
        }
        return map;
    }
}
