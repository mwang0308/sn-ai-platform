package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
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
        String conversationId = StringUtils.hasText(request.conversationId()) ? request.conversationId().trim() : "KBQA-" + System.currentTimeMillis();
        ConversationSessionEntity session = sessionRepository.findByConversationIdAndDeletedFalse(conversationId)
                .orElseGet(() -> createSession(conversationId, request));
        if (!StringUtils.hasText(session.getTitle())) {
            session.setTitle(shorten(request.question(), 80));
        }
        session.setStatus("ACTIVE");
        session.setKnowledgeBaseId(request.knowledgeBaseId());
        session.setUserId(request.userId());
        session = sessionRepository.save(session);

        int nextMessageNo = messageRepository.findTop1ByConversationIdAndDeletedFalseOrderByMessageNoDescIdDesc(conversationId)
                .map(item -> item.getMessageNo() + 1)
                .orElse(1);

        ConversationMessageEntity userMessage = new ConversationMessageEntity();
        userMessage.setConversationId(conversationId);
        userMessage.setMessageNo(nextMessageNo);
        userMessage.setRole("USER");
        userMessage.setMessageType("TEXT");
        userMessage.setContentFormat("PLAIN_TEXT");
        userMessage.setContent(request.question());
        userMessage.setStatus("COMPLETED");
        userMessage.setDeleted(false);
        userMessage = messageRepository.save(userMessage);

        ConversationMessageEntity assistantMessage = new ConversationMessageEntity();
        assistantMessage.setConversationId(conversationId);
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
                conversationId, userMessage.getId(), assistantMessage.getId());
        return new RagRoundPersistence(conversationId, assistantMessage.getId());
    }

    @Transactional
    public void completeKbQaRound(
            String conversationId,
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
        touchSession(conversationId, "ACTIVE");
    }

    @Transactional
    public void failKbQaRound(String conversationId, Long assistantMessageId, String errorMessage) {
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
        touchSession(conversationId, "ACTIVE");
    }

    @Transactional(readOnly = true)
    public List<ConversationSessionDto> listKbQaSessions(String knowledgeBaseId) {
        List<ConversationSessionEntity> sessions = StringUtils.hasText(knowledgeBaseId)
                ? sessionRepository.findTop20BySceneTypeAndKnowledgeBaseIdAndDeletedFalseOrderByUpdatedAtDesc(SCENE_KB_QA, knowledgeBaseId)
                : sessionRepository.findTop20BySceneTypeAndDeletedFalseOrderByUpdatedAtDesc(SCENE_KB_QA);
        List<ConversationSessionDto> out = new ArrayList<>();
        for (ConversationSessionEntity session : sessions) {
            List<ConversationMessageEntity> messages = messageRepository.findByConversationIdAndDeletedFalseOrderByMessageNoAscIdAsc(session.getConversationId());
            String lastPreview = messages.isEmpty() ? "" : shorten(messages.get(messages.size() - 1).getContent(), 120);
            out.add(new ConversationSessionDto(
                    session.getConversationId(),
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
    public ConversationHistoryDto loadConversation(String conversationId) {
        ConversationSessionEntity session = sessionRepository.findByConversationIdAndDeletedFalse(conversationId)
                .orElseThrow(() -> new IllegalArgumentException("session not found: " + conversationId));
        List<ConversationMessageEntity> messages = messageRepository.findByConversationIdAndDeletedFalseOrderByMessageNoAscIdAsc(conversationId);
        List<ConversationMessageDto> items = messages.stream().map(this::toDto).toList();
        String lastPreview = messages.isEmpty() ? "" : shorten(messages.get(messages.size() - 1).getContent(), 120);
        return new ConversationHistoryDto(
                new ConversationSessionDto(
                        session.getConversationId(),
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

    @Transactional(readOnly = true)
    public List<IntentDecisionContext.ConversationTurn> loadRecentTurns(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            return List.of();
        }
        return messageRepository.findTop12ByConversationIdAndDeletedFalseOrderByMessageNoDescIdDesc(conversationId.trim()).stream()
                .sorted(Comparator
                        .comparing((ConversationMessageEntity item) -> item.getMessageNo() == null ? 0 : item.getMessageNo())
                        .thenComparing(item -> item.getId() == null ? 0L : item.getId()))
                .map(item -> new IntentDecisionContext.ConversationTurn(item.getRole(), shorten(item.getContent(), 180)))
                .toList();
    }

    @Transactional(readOnly = true)
    public ChatMemoryContext buildChatMemory(String conversationId, String userId) {
        return new ChatMemoryContext(
                loadRecentTurns(conversationId),
                buildLongTermMemory(userId, conversationId)
        );
    }

    @Transactional(readOnly = true)
    public String buildLongTermMemory(String userId, String currentConversationId) {
        if (!StringUtils.hasText(userId)) {
            return "";
        }
        List<String> memories = sessionRepository.findTop5ByUserIdAndDeletedFalseOrderByUpdatedAtDesc(userId.trim()).stream()
                .filter(session -> !StringUtils.hasText(currentConversationId) || !currentConversationId.trim().equals(session.getConversationId()))
                .map(session -> "%s/%s/%s".formatted(
                        safe(session.getSceneType()),
                        safe(session.getStatus()),
                        shorten(session.getTitle(), 60)))
                .filter(StringUtils::hasText)
                .toList();
        if (memories.isEmpty()) {
            return "";
        }
        return String.join(" | ", memories);
    }

    private ConversationSessionEntity createSession(String conversationId, RagAnswerRequest request) {
        ConversationSessionEntity session = new ConversationSessionEntity();
        session.setConversationId(conversationId);
        session.setSceneType(SCENE_KB_QA);
        session.setUserId(request.userId());
        session.setKnowledgeBaseId(request.knowledgeBaseId());
        session.setTitle(shorten(request.question(), 80));
        session.setStatus("ACTIVE");
        session.setDeleted(false);
        return session;
    }

    private void touchSession(String conversationId, String status) {
        sessionRepository.findByConversationIdAndDeletedFalse(conversationId).ifPresent(session -> {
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

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public record RagRoundPersistence(String conversationId, Long assistantMessageId) {
    }

    public record ChatMemoryContext(
            List<IntentDecisionContext.ConversationTurn> recentTurns,
            String longTermMemory
    ) {
        public ChatMemoryContext {
            recentTurns = recentTurns == null ? List.of() : List.copyOf(recentTurns);
            longTermMemory = longTermMemory == null ? "" : longTermMemory.trim();
        }

        public boolean hasMemory() {
            return !recentTurns.isEmpty() || StringUtils.hasText(longTermMemory);
        }
    }
}
