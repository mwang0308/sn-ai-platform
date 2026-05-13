package org.sn.platform.chat.gateway.ws;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

@Component
public class ChatSessionRegistry {

    private final Map<String, Set<WebSocketSession>> conversationToUsers = new ConcurrentHashMap<>();
    private final Map<String, Set<WebSocketSession>> conversationToAdvisors = new ConcurrentHashMap<>();

    public void join(String conversationId, WsRole role, WebSocketSession session) {
        if (role == WsRole.ADVISOR) {
            conversationToAdvisors.computeIfAbsent(conversationId, (k) -> new CopyOnWriteArraySet<>()).add(session);
        } else {
            conversationToUsers.computeIfAbsent(conversationId, (k) -> new CopyOnWriteArraySet<>()).add(session);
        }
    }

    public void leave(String conversationId, WsRole role, WebSocketSession session) {
        if (conversationId == null || role == null) {
            return;
        }
        Set<WebSocketSession> set = role == WsRole.ADVISOR ? conversationToAdvisors.get(conversationId) : conversationToUsers.get(conversationId);
        if (set == null) {
            return;
        }
        set.remove(session);
    }

    public Set<WebSocketSession> users(String conversationId) {
        return conversationToUsers.getOrDefault(conversationId, Set.of());
    }

    public Set<WebSocketSession> advisors(String conversationId) {
        return conversationToAdvisors.getOrDefault(conversationId, Set.of());
    }

    public boolean hasAdvisor(String conversationId) {
        Set<WebSocketSession> advisors = conversationToAdvisors.get(conversationId);
        return advisors != null && !advisors.isEmpty();
    }
}

