package org.sn.platform.ai.internal.service;

import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.common.kb.FrontIndexConfigKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

@Service
public class KnowledgeRuleProfileClient {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRuleProfileClient.class);

    private final RestClient restClient;

    public KnowledgeRuleProfileClient(@Value("${sn.system-server.base-url:http://127.0.0.1:7771}") String systemServerBaseUrl) {
        this.restClient = RestClient.builder()
                .baseUrl(systemServerBaseUrl)
                .build();
    }

    public KnowledgeSearchProfile resolveProfile(String knowledgeBaseId) {
        if (!StringUtils.hasText(knowledgeBaseId)) {
            return KnowledgeSearchProfile.defaultProfile(null);
        }
        try {
            List<KnowledgeDocumentProfile> docs = restClient.get()
                    .uri("/api/kb/directories/{directoryId}/documents", knowledgeBaseId.trim())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<KnowledgeDocumentProfile>>() {
                    });
            return KnowledgeSearchProfile.fromDocuments(knowledgeBaseId.trim(), docs);
        } catch (Exception ex) {
            log.warn("[KnowledgeRuleProfileClient] 加载知识库规则失败 knowledgeBaseId={} error={}",
                    knowledgeBaseId, ex.getMessage(), ex);
            return KnowledgeSearchProfile.defaultProfile(knowledgeBaseId.trim());
        }
    }

    public record KnowledgeDocumentProfile(
            String documentId,
            String status,
            String frontIndexType,
            String fileRetrievalMode,
            Map<String, Object> chunkConfig
    ) {
    }

    public record KnowledgeSearchProfile(
            String knowledgeBaseId,
            String frontIndexType,
            String fileRetrievalMode,
            Map<String, Object> chunkConfig,
            int topK,
            int candidateK,
            boolean mixedRuleTypes
    ) {

        public static KnowledgeSearchProfile fromDocuments(String knowledgeBaseId, List<KnowledgeDocumentProfile> docs) {
            List<KnowledgeDocumentProfile> effectiveDocs = (docs == null ? List.<KnowledgeDocumentProfile>of() : docs).stream()
                    .filter(item -> item != null)
                    .filter(item -> "PUBLISHED".equalsIgnoreCase(item.status()) || "SAVED".equalsIgnoreCase(item.status()))
                    .toList();
            if (effectiveDocs.isEmpty()) {
                return defaultProfile(knowledgeBaseId);
            }
            String firstRuleType = normalizeRuleType(effectiveDocs.get(0).frontIndexType());
            boolean mixed = effectiveDocs.stream()
                    .map(KnowledgeDocumentProfile::frontIndexType)
                    .map(KnowledgeSearchProfile::normalizeRuleType)
                    .anyMatch(ruleType -> !ruleType.equals(firstRuleType));
            Map<String, Object> chunkConfig = effectiveDocs.get(0).chunkConfig() == null ? Map.of() : effectiveDocs.get(0).chunkConfig();
            String fileRetrievalMode = effectiveDocs.get(0).fileRetrievalMode();
            if (mixed) {
                return new KnowledgeSearchProfile(
                        knowledgeBaseId,
                        null,
                        fileRetrievalMode,
                        chunkConfig,
                        6,
                        24,
                        true
                );
            }
            return buildByRuleType(knowledgeBaseId, firstRuleType, fileRetrievalMode, chunkConfig);
        }

        public static KnowledgeSearchProfile defaultProfile(String knowledgeBaseId) {
            return new KnowledgeSearchProfile(
                    knowledgeBaseId,
                    null,
                    null,
                    Map.of(),
                    4,
                    16,
                    false
            );
        }

        private static KnowledgeSearchProfile buildByRuleType(
                String knowledgeBaseId,
                String frontIndexType,
                String fileRetrievalMode,
                Map<String, Object> chunkConfig
        ) {
            int topK = 4;
            int candidateK = 16;
            if ("PARENT_CHILD".equals(frontIndexType)) {
                topK = 6;
                candidateK = 24;
            } else if ("HYPOTHETICAL_QUESTION".equals(frontIndexType)) {
                int questionCount = intValue(chunkConfig.get("hypotheticalQuestionCount"), 3);
                topK = Math.max(4, Math.min(8, questionCount * 2));
                candidateK = Math.max(16, topK * 4);
            } else if ("METADATA".equals(frontIndexType)) {
                int recallCount = intValue(chunkConfig.get(FrontIndexConfigKeys.VECTOR_RECALL_COUNT),
                        intValue(chunkConfig.get(FrontIndexConfigKeys.METADATA_KEYWORD_COUNT), 4));
                topK = Math.max(1, recallCount);
                candidateK = topK;
            }
            return new KnowledgeSearchProfile(
                    knowledgeBaseId,
                    frontIndexType,
                    fileRetrievalMode,
                    chunkConfig == null ? Map.of() : chunkConfig,
                    topK,
                    candidateK,
                    false
            );
        }

        private static String normalizeRuleType(String frontIndexType) {
            if (!StringUtils.hasText(frontIndexType)) {
                return "SUMMARY";
            }
            return frontIndexType.trim().toUpperCase();
        }

        private static int intValue(Object value, int defaultValue) {
            if (value instanceof Number number) {
                return number.intValue();
            }
            if (value == null) {
                return defaultValue;
            }
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (Exception ex) {
                log.debug("[KnowledgeRuleProfileClient] chunkConfig 数值解析失败 value={} defaultValue={}", value, defaultValue, ex);
                return defaultValue;
            }
        }
    }
}
