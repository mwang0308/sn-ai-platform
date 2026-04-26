package org.sn.platform.chat.gateway.persistence;

import java.time.Instant;
import java.util.Optional;
import org.sn.platform.chat.gateway.core.ChatSessionStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConversationLogService {

    private final ConversationSessionRepository sessionRepo;
    private final ConversationMessageRepository messageRepo;

    public ConversationLogService(ConversationSessionRepository sessionRepo, ConversationMessageRepository messageRepo) {
        this.sessionRepo = sessionRepo;
        this.messageRepo = messageRepo;
    }

    @Transactional
    public void ensureSession(String sessionId, String userId, String knowledgeBaseId, ChatSessionStatus status) {
        ConversationSessionEntity s = sessionRepo.findById(sessionId).orElseGet(() -> {
            ConversationSessionEntity e = new ConversationSessionEntity();
            e.setSessionId(sessionId);
            e.setCreatedAt(Instant.now());
            return e;
        });
        if (userId != null && !userId.isBlank()) {
            s.setUserId(userId);
        }
        if (knowledgeBaseId != null && !knowledgeBaseId.isBlank()) {
            s.setKnowledgeBaseId(knowledgeBaseId);
        }
        s.setStatus(status == null ? ChatSessionStatus.ACTIVE.name() : status.name());
        s.setUpdatedAt(Instant.now());
        sessionRepo.save(s);
    }

    @Transactional
    public void updateStatus(String sessionId, ChatSessionStatus status) {
        sessionRepo.findById(sessionId).ifPresent(s -> {
            s.setStatus(status == null ? ChatSessionStatus.ACTIVE.name() : status.name());
            s.setUpdatedAt(Instant.now());
            sessionRepo.save(s);
        });
    }

    @Transactional(readOnly = true)
    public ChatSessionStatus getStatus(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return ChatSessionStatus.ACTIVE;
        }
        Optional<ConversationSessionEntity> s = sessionRepo.findById(sessionId.trim());
        if (s.isEmpty() || s.get().getStatus() == null || s.get().getStatus().isBlank()) {
            return ChatSessionStatus.ACTIVE;
        }
        try {
            return ChatSessionStatus.valueOf(s.get().getStatus());
        } catch (Exception ignored) {
            return ChatSessionStatus.ACTIVE;
        }
    }

    @Transactional
    public void appendMessage(
            String sessionId,
            String role,
            String sender,
            String content,
            String intent,
            String ticketId,
            Double confidence
    ) {
        if (sessionId == null || sessionId.isBlank() || content == null || content.isBlank()) {
            return;
        }
        ConversationMessageEntity m = new ConversationMessageEntity();
        m.setSessionId(sessionId.trim());
        m.setRole(role == null ? "UNKNOWN" : role);
        m.setSender(sender);
        m.setContent(content);
        m.setIntent(intent);
        m.setTicketId(ticketId);
        m.setConfidence(confidence);
        m.setCreatedAt(Instant.now());
        messageRepo.save(m);
    }
}
