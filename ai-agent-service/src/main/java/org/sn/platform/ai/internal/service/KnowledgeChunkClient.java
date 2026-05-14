package org.sn.platform.ai.internal.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class KnowledgeChunkClient {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeChunkClient.class);

    private final RestClient restClient;

    public KnowledgeChunkClient(@Value("${sn.system-server.base-url:http://127.0.0.1:7771}") String systemServerBaseUrl) {
        this.restClient = RestClient.builder()
                .baseUrl(systemServerBaseUrl)
                .build();
    }

    public Map<String, String> loadChunkTextsByIds(Set<String> chunkIds) {
        if (chunkIds == null || chunkIds.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, String> response = restClient.post()
                    .uri("/api/kb/internal/chunks/texts")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(new ChunkTextQueryRequest(List.copyOf(chunkIds)))
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, String>>() {
                    });
            return response == null ? Map.of() : new LinkedHashMap<>(response);
        } catch (Exception ex) {
            log.warn("[KnowledgeChunkClient] 加载父分片文本失败 chunkIds={} error={}", chunkIds.size(), ex.getMessage(), ex);
            return Map.of();
        }
    }

    private record ChunkTextQueryRequest(List<String> chunkIds) {
    }
}
