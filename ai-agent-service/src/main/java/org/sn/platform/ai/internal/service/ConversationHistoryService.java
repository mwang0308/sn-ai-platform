package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.ConversationHistoryDto;
import org.sn.platform.ai.internal.dto.ConversationMessageDto;
import org.sn.platform.ai.internal.dto.ConversationSessionDto;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagSource;
import org.sn.platform.ai.internal.persistence.ConversationMessageEntity;
import org.sn.platform.ai.internal.persistence.ConversationMessageRepository;
import org.sn.platform.ai.internal.persistence.ConversationSessionEntity;
import org.sn.platform.ai.internal.persistence.ConversationSessionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class ConversationHistoryService {

    public static final String SCENE_KB_QA = "KB_QA";
    private static final Logger log = LoggerFactory.getLogger(ConversationHistoryService.class);
    private static final TypeReference<List<RagSource>> RAG_SOURCE_LIST_TYPE = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final ConversationSessionRepository sessionRepository;
    private final ConversationMessageRepository messageRepository;
    private final ObjectMapper objectMapper;

    public ConversationHistoryService(
            ConversationSessionRepository sessionRepository,
            ConversationMessageRepository messageRepository,
            ObjectMapper objectMapper
    ) {
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RagRoundPersistence beginKbQaRound(RagAnswerRequest request) {
        String sessionId = StringUtils.hasText(request.sessionId()) ? request.sessionId().trim() : "KBQA-" + System.currentTimeMillis();
        ConversationSessionEntity session = sessionRepository.findBySessionIdAndDeletedFalse(sessionId)
                .orElseGet(() -> createSession(sessionId, request));
        if (!StringUtils.hasText(session.getTitle())) {
            session.setTitle(shorten(request.question(), 80));
        }
        session.setStatus("ACTIVE");
        session.setKnowledgeBaseId(request.knowledgeBaseId());
        session.setUserId(request.userId());
        session = sessionRepository.save(session);

        int nextMessageNo = messageRepository.findTop1BySessionIdAndDeletedFalseOrderByMessageNoDescIdDesc(sessionId)
                .map(item -> item.getMessageNo() + 1)
                .orElse(1);

        ConversationMessageEntity userMessage = new ConversationMessageEntity();
        userMessage.setSessionId(sessionId);
        userMessage.setMessageNo(nextMessageNo);
        userMessage.setRole("USER");
        userMessage.setMessageType("TEXT");
        userMessage.setContentFormat("PLAIN_TEXT");
        userMessage.setContent(request.question());
        userMessage.setStatus("COMPLETED");
        userMessage.setDeleted(false);
        userMessage = messageRepository.save(userMessage);

        ConversationMessageEntity assistantMessage = new ConversationMessageEntity();
        assistantMessage.setSessionId(sessionId);
        assistantMessage.setMessageNo(nextMessageNo + 1);
        assistantMessage.setRole("ASSISTANT");
        assistantMessage.setMessageType("TEXT");
        assistantMessage.setContentFormat("MARKDOWN");
        assistantMessage.setContent("");
        assistantMessage.setStatus("STREAMING");
        assistantMessage.setDeleted(false);
        assistantMessage.setMetaJson(writeJson(Map.of(
                "question", request.question(),
                "knowledgeBaseId", request.knowledgeBaseId()
        )));
        assistantMessage = messageRepository.save(assistantMessage);

        log.info("[会话消息] 已创建KB问答轮次 会话ID={} 用户消息ID={} 助手消息ID={}",
                sessionId, userMessage.getId(), assistantMessage.getId());
        return new RagRoundPersistence(sessionId, assistantMessage.getId());
    }

    @Transactional
    public void completeKbQaRound(
            String sessionId,
            Long assistantMessageId,
            String answer,
            List<RagSource> sources,
            Double confidence,
            Boolean needHuman
    ) {
        ConversationMessageEntity assistantMessage = messageRepository.findById(assistantMessageId)
                .orElseThrow(() -> new IllegalArgumentException("assistant message not found: " + assistantMessageId));
        assistantMessage.setContent(answer);
        assistantMessage.setStatus("COMPLETED");
        assistantMessage.setTraceJson(writeJson(sources == null ? List.of() : sources));
        Map<String, Object> meta = readMap(assistantMessage.getMetaJson());
        meta.put("confidence", confidence);
        meta.put("needHuman", needHuman);
        assistantMessage.setMetaJson(writeJson(meta));
        messageRepository.save(assistantMessage);
        touchSession(sessionId, "ACTIVE");
    }

    @Transactional
    public void failKbQaRound(String sessionId, Long assistantMessageId, String errorMessage) {
        Optional<ConversationMessageEntity> optional = messageRepository.findById(assistantMessageId);
        if (optional.isEmpty()) {
            return;
        }
        ConversationMessageEntity assistantMessage = optional.get();
        if (!StringUtils.hasText(assistantMessage.getContent())) {
            assistantMessage.setContent(errorMessage);
        }
        assistantMessage.setStatus("FAILED");
        Map<String, Object> meta = readMap(assistantMessage.getMetaJson());
        meta.put("error", errorMessage);
        assistantMessage.setMetaJson(writeJson(meta));
        messageRepository.save(assistantMessage);
        touchSession(sessionId, "ACTIVE");
    }

    @Transactional(readOnly = true)
    public List<ConversationSessionDto> listKbQaSessions(String knowledgeBaseId) {
        List<ConversationSessionEntity> sessions = StringUtils.hasText(knowledgeBaseId)
                ? sessionRepository.findTop20BySceneTypeAndKnowledgeBaseIdAndDeletedFalseOrderByUpdatedAtDesc(SCENE_KB_QA, knowledgeBaseId)
                : sessionRepository.findTop20BySceneTypeAndDeletedFalseOrderByUpdatedAtDesc(SCENE_KB_QA);
        List<ConversationSessionDto> out = new ArrayList<>();
        for (ConversationSessionEntity session : sessions) {
            List<ConversationMessageEntity> messages = messageRepository.findBySessionIdAndDeletedFalseOrderByMessageNoAscIdAsc(session.getSessionId());
            String lastPreview = messages.isEmpty() ? "" : shorten(messages.get(messages.size() - 1).getContent(), 120);
            out.add(new ConversationSessionDto(
                    session.getSessionId(),
                    session.getSceneType(),
                    session.getKnowledgeBaseId(),
                    session.getTitle(),
                    session.getStatus(),
                    lastPreview,
                    messages.size(),
                    session.getUpdatedAt()
            ));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public ConversationHistoryDto loadConversation(String sessionId) {
        ConversationSessionEntity session = sessionRepository.findBySessionIdAndDeletedFalse(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("session not found: " + sessionId));
        List<ConversationMessageEntity> messages = messageRepository.findBySessionIdAndDeletedFalseOrderByMessageNoAscIdAsc(sessionId);
        List<ConversationMessageDto> items = messages.stream().map(this::toDto).toList();
        String lastPreview = messages.isEmpty() ? "" : shorten(messages.get(messages.size() - 1).getContent(), 120);
        return new ConversationHistoryDto(
                new ConversationSessionDto(
                        session.getSessionId(),
                        session.getSceneType(),
                        session.getKnowledgeBaseId(),
                        session.getTitle(),
                        session.getStatus(),
                        lastPreview,
                        messages.size(),
                        session.getUpdatedAt()
                ),
                items
        );
    }

    private ConversationSessionEntity createSession(String sessionId, RagAnswerRequest request) {
        ConversationSessionEntity session = new ConversationSessionEntity();
        session.setSessionId(sessionId);
        session.setSceneType(SCENE_KB_QA);
        session.setUserId(request.userId());
        session.setKnowledgeBaseId(request.knowledgeBaseId());
        session.setTitle(shorten(request.question(), 80));
        session.setStatus("ACTIVE");
        session.setDeleted(false);
        return session;
    }

    private void touchSession(String sessionId, String status) {
        sessionRepository.findBySessionIdAndDeletedFalse(sessionId).ifPresent(session -> {
            session.setStatus(status);
            sessionRepository.save(session);
        });
    }

    private ConversationMessageDto toDto(ConversationMessageEntity entity) {
        Map<String, Object> meta = readMap(entity.getMetaJson());
        return new ConversationMessageDto(
                entity.getId() == null ? null : String.valueOf(entity.getId()),
                entity.getMessageNo() == null ? 0 : entity.getMessageNo(),
                entity.getRole(),
                entity.getMessageType(),
                entity.getContentFormat(),
                entity.getContent(),
                entity.getStatus(),
                meta.get("question") == null ? null : String.valueOf(meta.get("question")),
                readSources(entity.getTraceJson()),
                meta.get("confidence") instanceof Number number ? number.doubleValue() : null,
                meta.get("needHuman") instanceof Boolean bool ? bool : null,
                entity.getCreatedAt()
        );
    }

    private List<RagSource> readSources(String traceJson) {
        if (!StringUtils.hasText(traceJson)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(traceJson, RAG_SOURCE_LIST_TYPE);
        } catch (Exception ex) {
            log.warn("[会话消息] 解析溯源失败 traceJson={}", shorten(traceJson, 160));
            return List.of();
        }
    }

    private Map<String, Object> readMap(String metaJson) {
        if (!StringUtils.hasText(metaJson)) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(metaJson, MAP_TYPE);
        } catch (Exception ex) {
            log.warn("[会话消息] 解析消息元数据失败 metaJson={}", shorten(metaJson, 160));
            return new HashMap<>();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("write json failed", ex);
        }
    }

    private String shorten(String text, int max) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "...";
    }

    public record RagRoundPersistence(String sessionId, Long assistantMessageId) {
    }
}
