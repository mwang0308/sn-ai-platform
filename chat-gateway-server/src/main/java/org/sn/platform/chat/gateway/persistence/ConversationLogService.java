package org.sn.platform.chat.gateway.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.core.ChatSessionStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConversationLogService {

    private static final Logger log = LoggerFactory.getLogger(ConversationLogService.class);

    private final ConversationSessionRepository sessionRepo;
    private final ConversationMessageRepository messageRepo;

    public ConversationLogService(ConversationSessionRepository sessionRepo, ConversationMessageRepository messageRepo) {
        this.sessionRepo = sessionRepo;
        this.messageRepo = messageRepo;
    }

    @Transactional
    public void ensureSession(String conversationId, String userId, String knowledgeBaseId, ChatSessionStatus status) {
        if (conversationId == null || conversationId.isBlank()) {
            return;
        }
        Instant now = Instant.now();
        sessionRepo.upsertSession(
                conversationId.trim(),
                blankToNull(userId),
                blankToNull(knowledgeBaseId),
                status == null ? ChatSessionStatus.ACTIVE.name() : status.name(),
                now,
                now
        );
        log.info("[ConversationLogService] 会话已确保存在 conversationId={} userId={} knowledgeBaseId={} status={}",
                conversationId.trim(), blankToNull(userId), blankToNull(knowledgeBaseId),
                status == null ? ChatSessionStatus.ACTIVE.name() : status.name());
    }

    @Transactional
    public void updateStatus(String conversationId, ChatSessionStatus status) {
        sessionRepo.findById(conversationId).ifPresent(s -> {
            s.setStatus(status == null ? ChatSessionStatus.ACTIVE.name() : status.name());
            s.setUpdatedAt(Instant.now());
            sessionRepo.save(s);
            log.info("[ConversationLogService] 会话状态更新 conversationId={} status={}", conversationId, s.getStatus());
        });
    }

    @Transactional(readOnly = true)
    public ChatSessionStatus getStatus(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return ChatSessionStatus.ACTIVE;
        }
        Optional<ConversationSessionEntity> s = sessionRepo.findById(conversationId.trim());
        if (s.isEmpty() || s.get().getStatus() == null || s.get().getStatus().isBlank()) {
            return ChatSessionStatus.ACTIVE;
        }
        try {
            return ChatSessionStatus.valueOf(s.get().getStatus());
        } catch (Exception ex) {
            log.warn("[ConversationLogService] 会话状态值非法，降级为 ACTIVE conversationId={} status={}",
                    conversationId, s.get().getStatus(), ex);
            return ChatSessionStatus.ACTIVE;
        }
    }

    @Transactional(readOnly = true)
    public List<ConversationMessageEntity> loadMessages(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return List.of();
        }
        return messageRepo.findTop200ByConversationIdOrderByCreatedAtAsc(conversationId.trim());
    }

    @Transactional
    public void appendMessage(
            String conversationId,
            String role,
            String sender,
            String content,
            String intent,
            String ticketId,
            Double confidence
    ) {
        if (conversationId == null || conversationId.isBlank() || content == null || content.isBlank()) {
            return;
        }
        ConversationMessageEntity m = new ConversationMessageEntity();
        m.setConversationId(conversationId.trim());
        m.setRole(role == null ? "UNKNOWN" : role);
        m.setSender(sender);
        m.setContent(content);
        m.setIntent(intent);
        m.setTicketId(ticketId);
        m.setConfidence(confidence);
        m.setCreatedAt(Instant.now());
        messageRepo.save(m);
        log.info("[ConversationLogService] 消息已落库 conversationId={} role={} sender={} intent={} ticketId={} confidence={} content={}",
                conversationId.trim(), m.getRole(), sender, intent, ticketId, confidence, trim(content, 200));
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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
