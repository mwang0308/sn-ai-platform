package org.sn.platform.chat.gateway.internal.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

@Component
public class AiAgentRagStreamClient {

    private static final Logger log = LoggerFactory.getLogger(AiAgentRagStreamClient.class);

    private final String agentBaseUrl;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public AiAgentRagStreamClient(
            @Value("${sn.agent.base-url}") String agentBaseUrl,
            ObjectMapper objectMapper
    ) {
        this.agentBaseUrl = agentBaseUrl == null ? "" : agentBaseUrl.trim();
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public void stream(RagAnswerRequest request, Consumer<RagStreamEvent> eventConsumer) {
        try {
            String body = objectMapper.writeValueAsString(request);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(agentBaseUrl + "/api/admin/rag/stream"))
                    .timeout(Duration.ofMinutes(3))
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Stream<String>> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofLines());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("ai-agent rag stream HTTP " + response.statusCode());
            }
            try (Stream<String> lines = response.body()) {
                lines.forEach(line -> handleSseLine(line, eventConsumer));
            }
        } catch (Exception ex) {
            log.warn("[AiAgentRagStreamClient] RAG 流式调用失败 conversationId={} knowledgeBaseId={} error={}",
                    request == null ? null : request.conversationId(),
                    request == null ? null : request.knowledgeBaseId(),
                    ex.getMessage(),
                    ex);
            throw new IllegalStateException("rag stream failed", ex);
        }
    }

    private void handleSseLine(String line, Consumer<RagStreamEvent> eventConsumer) {
        if (line == null || !line.startsWith("data:")) {
            return;
        }
        String json = line.substring("data:".length()).trim();
        if (json.isEmpty()) {
            return;
        }
        try {
            RagStreamEvent event = objectMapper.readValue(json, RagStreamEvent.class);
            if (eventConsumer != null) {
                eventConsumer.accept(event);
            }
        } catch (Exception ex) {
            log.warn("[AiAgentRagStreamClient] RAG SSE 事件解析失败 data={} error={}", json, ex.getMessage(), ex);
        }
    }
}
