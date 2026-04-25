package org.sn.platform.chat.gateway.ws;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

@Component
public class ChatSessionRegistry {

    private final Map<String, Set<WebSocketSession>> sessionToUsers = new ConcurrentHashMap<>();
    private final Map<String, Set<WebSocketSession>> sessionToAdvisors = new ConcurrentHashMap<>();

    public void join(String sessionId, WsRole role, WebSocketSession session) {
        if (role == WsRole.ADVISOR) {
            sessionToAdvisors.computeIfAbsent(sessionId, (k) -> new CopyOnWriteArraySet<>()).add(session);
        } else {
            sessionToUsers.computeIfAbsent(sessionId, (k) -> new CopyOnWriteArraySet<>()).add(session);
        }
    }

    public void leave(String sessionId, WsRole role, WebSocketSession session) {
        if (sessionId == null || role == null) {
            return;
        }
        Set<WebSocketSession> set = role == WsRole.ADVISOR ? sessionToAdvisors.get(sessionId) : sessionToUsers.get(sessionId);
        if (set == null) {
            return;
        }
        set.remove(session);
    }

    public Set<WebSocketSession> users(String sessionId) {
        return sessionToUsers.getOrDefault(sessionId, Set.of());
    }

    public Set<WebSocketSession> advisors(String sessionId) {
        return sessionToAdvisors.getOrDefault(sessionId, Set.of());
    }

    public boolean hasAdvisor(String sessionId) {
        Set<WebSocketSession> advisors = sessionToAdvisors.get(sessionId);
        return advisors != null && !advisors.isEmpty();
    }
}

