package org.sn.platform.chat.gateway.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);

    private static final String ATTR_CONVERSATION_ID = "sn.conversationId";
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
        // ws://localhost:7772/ws/chat?conversationId=S-xxx&role=USER&userId=u-001
        // ws://localhost:7772/ws/chat?conversationId=S-xxx&role=ADVISOR&advisorName=admin
        Map<String, String> qp = parseQueryParams(session.getUri());
        String conversationId = qp.getOrDefault("conversationId", "");
        String role = qp.getOrDefault("role", "USER");
        String userId = qp.getOrDefault("userId", "");
        String advisorName = qp.getOrDefault("advisorName", "");
        log.info("[ChatWebSocketHandler] WS 建连成功 webSocketSessionId={} conversationId={} role={} userId={} advisorName={}",
                session.getId(), conversationId, role, userId, advisorName);

        if (!conversationId.isBlank()) {
            WsRole wsRole = safeRole(role);
            bindSession(session, conversationId, wsRole, userId, advisorName);
            send(session, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    conversationId,
                    wsRole,
                    "system",
                    "connected",
                    null,
                    null,
                    null,
                    0,
                    List.of(),
                    Map.of(),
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
                    null,
                    0,
                    List.of(),
                    Map.of(),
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
            log.warn("[ChatWebSocketHandler] WS 消息解析失败 webSocketSessionId={} payload={} error={}",
                    session.getId(), trim(message.getPayload(), 300), ex.getMessage(), ex);
            send(session, error("invalid json"));
            return;
        }
        log.info("[ChatWebSocketHandler] 收到 WS 消息 webSocketSessionId={} type={} inboundConversationId={} role={} content={} forceHuman={}",
                session.getId(), inbound.type(), inbound.conversationId(), inbound.role(), trim(inbound.content(), 200), inbound.forceHuman());

        if (inbound.type() == WsMessageType.REGISTER) {
            // REGISTER：把当前 WS 连接绑定到某个 conversationId，并记录 role（用户/顾问）。
            String conversationId = normalizeConversationId(inbound.conversationId());
            WsRole role = inbound.role() == null ? WsRole.USER : inbound.role();
            bindSession(session, conversationId, role, inbound.userId(), inbound.advisorName());
            log.info("[ChatWebSocketHandler] WS REGISTER 完成 webSocketSessionId={} conversationId={} role={} userId={} advisorName={}",
                    session.getId(), conversationId, role, inbound.userId(), inbound.advisorName());
            send(session, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    conversationId,
                    role,
                    "system",
                    "registered",
                    null,
                    null,
                    null,
                    0,
                    List.of(),
                    Map.of(),
                    Instant.now()
            ));
            return;
        }

        String conversationId = (String) session.getAttributes().get(ATTR_CONVERSATION_ID);
        WsRole role = (WsRole) session.getAttributes().get(ATTR_ROLE);
        if (conversationId == null || role == null) {
            // 没绑定会话就不处理 CHAT，避免“无会话的消息”在服务端找不到路由。
            log.warn("[ChatWebSocketHandler] WS CHAT 被拒绝，缺少会话绑定 webSocketSessionId={}", session.getId());
            send(session, error("missing REGISTER"));
            return;
        }

        if (inbound.type() != WsMessageType.CHAT && inbound.type() != WsMessageType.SLOT_SUBMIT) {
            send(session, error("unsupported type"));
            return;
        }

        if (role == WsRole.ADVISOR) {
            log.info("[ChatWebSocketHandler] 顾问消息桥接 conversationId={} advisorName={} content={}",
                    conversationId, session.getAttributes().getOrDefault(ATTR_ADVISOR_NAME, "advisor"), trim(inbound.content(), 200));
            // 顾问消息：直接桥接发给用户（不走 Agent），并把会话标记为 IN_HUMAN。
            orchestrator.markInHuman(conversationId);
            conversationLogService.appendMessage(conversationId, "ADVISOR",
                    (String) session.getAttributes().getOrDefault(ATTR_ADVISOR_NAME, "advisor"),
                    inbound.content(),
                    "HUMAN_HANDOFF",
                    null,
                    1.0
            );
            broadcaster.toUsers(conversationId, new WsOutboundMessage(
                    WsMessageType.CHAT,
                    conversationId,
                        WsRole.ADVISOR,
                        (String) session.getAttributes().getOrDefault(ATTR_ADVISOR_NAME, "advisor"),
                        inbound.content(),
                        "HUMAN_HANDOFF",
                        null,
                        null,
                        1.0,
                        List.of(),
                        Map.of(),
                        Instant.now()
                ));
            return;
        }

        // 用户消息：如果处于转人工流程（WAITING_HUMAN/IN_HUMAN）则优先桥接到顾问，否则走 Agent。
        ChatSessionStatus status = orchestrator.getStatus(conversationId);
        log.info("[ChatWebSocketHandler] 用户消息进入路由 conversationId={} status={} hasAdvisor={} content={}",
                conversationId, status, registry.hasAdvisor(conversationId), trim(inbound.content(), 200));
        if (status == ChatSessionStatus.WAITING_HUMAN || status == ChatSessionStatus.IN_HUMAN || registry.hasAdvisor(conversationId)) {
            // 已经转人工：有顾问就转发给顾问；没有顾问就回复“等待接单”。
            if (registry.hasAdvisor(conversationId)) {
                log.info("[ChatWebSocketHandler] 用户消息桥接给顾问 conversationId={}", conversationId);
                conversationLogService.appendMessage(conversationId, "USER",
                        (String) session.getAttributes().getOrDefault(ATTR_USER_ID, "user"),
                        inbound.content(),
                        "HUMAN_HANDOFF",
                        null,
                        1.0
                );
                broadcaster.toAdvisors(conversationId, new WsOutboundMessage(
                        WsMessageType.CHAT,
                        conversationId,
                        WsRole.USER,
                        (String) session.getAttributes().getOrDefault(ATTR_USER_ID, "user"),
                        inbound.content(),
                        "HUMAN_HANDOFF",
                        null,
                        null,
                        1.0,
                        List.of(),
                        Map.of(),
                        Instant.now()
                ));
            } else {
                log.info("[ChatWebSocketHandler] 会话等待顾问接入 conversationId={}", conversationId);
                send(session, new WsOutboundMessage(
                        WsMessageType.SYSTEM,
                        conversationId,
                        WsRole.USER,
                        "system",
                        "waiting for advisor",
                        "HUMAN_HANDOFF",
                        null,
                        null,
                        1.0,
                        List.of(),
                        Map.of(),
                        Instant.now()
                ));
            }
            return;
        }

        // Agent 路径：复用 REST 的 ChatOrchestrator（路由 -> RAG/转人工/讨论组/报账占位）。
        String inboundContent = inbound.type() == WsMessageType.SLOT_SUBMIT
                ? null
                : inbound.content();
        ChatSendResponse response = orchestrator.handle(new ChatSendRequest(
                conversationId,
                (String) session.getAttributes().getOrDefault(ATTR_USER_ID, "u-unknown"),
                inbound.knowledgeBaseId(),
                inbound.traceId(),
                inbound.type() == WsMessageType.SLOT_SUBMIT ? "form" : "text",
                inboundContent,
                inbound.slotValues(),
                inbound.forceHuman()
        ));
        log.info("[ChatWebSocketHandler] Agent 响应返回 conversationId={} intent={} ticketId={} confidence={} message={}",
                conversationId, response.intent(), response.ticketId(), response.confidence(), trim(response.message(), 240));

        // 给用户侧回推两条消息：普通聊天时回显用户输入；表单提交时前端通常已本地渲染，不重复 echo。
        if (inbound.type() == WsMessageType.CHAT && inbound.content() != null && !inbound.content().isBlank()) {
            broadcaster.toUsers(conversationId, new WsOutboundMessage(
                    WsMessageType.CHAT,
                    conversationId,
                    WsRole.USER,
                    "用户",
                    inbound.content(),
                    response.intent(),
                    null,
                    response.ticketId(),
                    response.confidence(),
                    List.of(),
                    Map.of(),
                    Instant.now()
            ));
        }
        broadcaster.toUsers(conversationId, new WsOutboundMessage(
                WsMessageType.CHAT,
                conversationId,
                WsRole.USER,
                "AI",
                response.message(),
                response.intent(),
                response.answerMode(),
                response.ticketId(),
                response.confidence(),
                response.sources(),
                response.interaction() == null ? Map.of() : response.interaction(),
                Instant.now()
        ));

        if (response.requiredSlots() != null && !response.requiredSlots().isEmpty()) {
            broadcaster.toUsers(conversationId, new WsOutboundMessage(
                    WsMessageType.FORM_REQUEST,
                    conversationId,
                    WsRole.USER,
                    "system",
                    "请补齐表单后继续流程",
                    response.intent(),
                    null,
                    response.ticketId(),
                    response.confidence(),
                    List.of(),
                    response.interaction() == null ? Map.of("requiredSlots", response.requiredSlots()) : response.interaction(),
                    Instant.now()
            ));
        }

        // 如果本次被路由为转人工，通知顾问侧“有新工单/新会话可以接入”。
        if ("HUMAN_HANDOFF".equalsIgnoreCase(response.intent())) {
            log.info("[ChatWebSocketHandler] 会话进入转人工通知顾问侧 conversationId={} ticketId={}", conversationId, response.ticketId());
            broadcaster.toAdvisors(conversationId, new WsOutboundMessage(
                    WsMessageType.SYSTEM,
                    conversationId,
                    WsRole.ADVISOR,
                    "system",
                    "new ticket: " + (response.ticketId() == null ? "-" : response.ticketId()),
                    response.intent(),
                    null,
                    response.ticketId(),
                    response.confidence(),
                    List.of(),
                    Map.of(),
                    Instant.now()
            ));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String conversationId = (String) session.getAttributes().get(ATTR_CONVERSATION_ID);
        WsRole role = (WsRole) session.getAttributes().get(ATTR_ROLE);
        log.info("[ChatWebSocketHandler] WS 连接关闭 webSocketSessionId={} conversationId={} role={} closeStatus={}",
                session.getId(), conversationId, role, status);
        registry.leave(conversationId, role, session);
    }

    private void bindSession(WebSocketSession session, String conversationId, WsRole role, String userId, String advisorName) {
        // 把会话信息挂到 WS Session attributes 上，便于后续每条消息都能找到 conversationId/role。
        session.getAttributes().put(ATTR_CONVERSATION_ID, conversationId);
        session.getAttributes().put(ATTR_ROLE, role);
        if (userId != null && !userId.isBlank()) {
            session.getAttributes().put(ATTR_USER_ID, userId);
        }
        if (advisorName != null && !advisorName.isBlank()) {
            session.getAttributes().put(ATTR_ADVISOR_NAME, advisorName);
        }
        registry.join(conversationId, role, session);
        // 确保会话元信息落库（WS 可能先于 REST 建立）
        conversationLogService.ensureSession(conversationId, userId, null, orchestrator.getStatus(conversationId));
        log.info("[ChatWebSocketHandler] WS 绑定会话完成 webSocketSessionId={} conversationId={} role={} userId={} advisorName={}",
                session.getId(), conversationId, role, userId, advisorName);
    }

    private void send(WebSocketSession session, WsOutboundMessage msg) {
        try {
            if (!session.isOpen()) {
                return;
            }
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(msg)));
        } catch (Exception ex) {
            log.warn("[ChatWebSocketHandler] WS 发送消息失败 webSocketSessionId={} messageType={} conversationId={} error={}",
                    session == null ? null : session.getId(),
                    msg == null ? null : msg.type(),
                    msg == null ? null : msg.conversationId(),
                    ex.getMessage(),
                    ex);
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
                null,
                0,
                List.of(),
                Map.of(),
                Instant.now()
        );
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
