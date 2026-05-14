package org.sn.platform.chat.gateway.push;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.ws.ChatSessionRegistry;
import org.sn.platform.chat.gateway.ws.WsOutboundMessage;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * WebSocket 广播器：根据 conversationId 给用户侧/顾问侧连接广播消息。
 * <p>
 * 说明：ChatWebSocketHandler 负责协议解析与路由，这里只负责“把消息发出去”。
 */
@Component
public class WsBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(WsBroadcaster.class);

    private final ObjectMapper objectMapper;
    private final ChatSessionRegistry registry;

    public WsBroadcaster(ObjectMapper objectMapper, ChatSessionRegistry registry) {
        this.objectMapper = objectMapper;
        this.registry = registry;
    }

    public void toUsers(String conversationId, WsOutboundMessage msg) {
        for (WebSocketSession s : registry.users(conversationId)) {
            send(s, msg);
        }
    }

    public void toAdvisors(String conversationId, WsOutboundMessage msg) {
        for (WebSocketSession s : registry.advisors(conversationId)) {
            send(s, msg);
        }
    }

    private void send(WebSocketSession session, WsOutboundMessage msg) {
        try {
            if (!session.isOpen()) {
                return;
            }
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(msg)));
        } catch (Exception ex) {
            log.warn("[WsBroadcaster] WS 广播发送失败 webSocketSessionId={} messageType={} conversationId={} error={}",
                    session == null ? null : session.getId(),
                    msg == null ? null : msg.type(),
                    msg == null ? null : msg.conversationId(),
                    ex.getMessage(),
                    ex);
        }
    }
}
