package org.sn.platform.chat.gateway.ws;

import java.util.List;
import java.util.Map;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
import org.sn.platform.chat.gateway.internal.agent.AiAgentRagStreamClient;
import org.sn.platform.chat.gateway.internal.agent.IntentType;
import org.sn.platform.chat.gateway.internal.agent.RagAnswerRequest;
import org.sn.platform.chat.gateway.internal.agent.RagSource;
import org.sn.platform.chat.gateway.internal.agent.RouteResult;
import org.sn.platform.chat.gateway.push.WsBroadcaster;
import org.sn.platform.chat.gateway.web.dto.ChatSendRequest;
import org.sn.platform.chat.gateway.web.dto.ChatSourceDto;
import org.springframework.stereotype.Component;

@Component
public class AnswerStreamForwarder {

    private final WsBroadcaster broadcaster;
    private final ChatOrchestrator orchestrator;
    private final AiAgentRagStreamClient streamClient;

    public AnswerStreamForwarder(WsBroadcaster broadcaster, ChatOrchestrator orchestrator, AiAgentRagStreamClient streamClient) {
        this.broadcaster = broadcaster;
        this.orchestrator = orchestrator;
        this.streamClient = streamClient;
    }

    public void forward(String conversationId, ChatSendRequest request, RouteResult route) {
        StreamState state = new StreamState(route.confidence());
        send(conversationId, "", route.confidence(), null, List.of(), Map.of(
                "streaming", true,
                "streamEvent", "start",
                "status", "开始生成回答..."
        ));
        try {
            streamClient.stream(new RagAnswerRequest(
                    request.content(),
                    conversationId,
                    request.userId(),
                    request.knowledgeBaseId(),
                    request.traceId()
            ), event -> {
                if (event == null) {
                    return;
                }
                state.updateMetadata(event.confidence(), event.answerMode(), event.sources());
                switch (String.valueOf(event.type()).toLowerCase()) {
                    case "delta" -> {
                        state.append(event.delta());
                        send(conversationId, event.delta(), state.confidence(), state.answerMode(), state.sources(),
                                Map.of("streaming", true, "streamEvent", "delta"));
                    }
                    case "retrieved" -> send(conversationId, event.message(), state.confidence(), state.answerMode(), state.sources(),
                            Map.of("streaming", true, "streamEvent", "retrieved", "status", event.message() == null ? "" : event.message()));
                    case "complete" -> {
                        state.complete(event.answer());
                        send(conversationId, state.finalAnswer(), state.confidence(), state.answerMode(), state.sources(),
                                Map.of("streaming", false, "streamEvent", "complete"));
                    }
                    default -> {
                    }
                }
            });
            orchestrator.appendAiMessage(conversationId, state.persistableAnswer(), IntentType.GENERAL_QA.name(), null, state.confidence());
        } catch (Exception ex) {
            String message = "流式问答失败：" + ex.getMessage();
            send(conversationId, message, 0, "ERROR", List.of(), Map.of("streaming", false, "streamEvent", "error"));
            orchestrator.appendAiMessage(conversationId, message, IntentType.GENERAL_QA.name(), null, 0.0);
        }
    }

    private void send(
            String conversationId,
            String content,
            double confidence,
            String answerMode,
            List<ChatSourceDto> sources,
            Map<String, Object> payload
    ) {
        broadcaster.toUsers(conversationId, WsMessages.chat(
                conversationId,
                WsRole.USER,
                "AI",
                content,
                IntentType.GENERAL_QA.name(),
                answerMode,
                null,
                confidence,
                sources,
                payload
        ));
    }

    private static List<ChatSourceDto> toChatSources(List<RagSource> ragSources) {
        if (ragSources == null || ragSources.isEmpty()) {
            return List.of();
        }
        return ragSources.stream()
                .map(source -> new ChatSourceDto(source.sourceName(), source.chunkText(), source.pageNo()))
                .toList();
    }

    private static final class StreamState {
        private final StringBuilder answer = new StringBuilder();
        private List<ChatSourceDto> sources = List.of();
        private String completedAnswer = "";
        private double confidence;
        private String answerMode;

        private StreamState(double confidence) {
            this.confidence = confidence;
        }

        private void updateMetadata(Double confidence, String answerMode, List<RagSource> ragSources) {
            if (confidence != null) {
                this.confidence = confidence;
            }
            if (answerMode != null && !answerMode.isBlank()) {
                this.answerMode = answerMode;
            }
            if (ragSources != null) {
                this.sources = toChatSources(ragSources);
            }
        }

        private void append(String delta) {
            if (delta != null) {
                answer.append(delta);
            }
        }

        private void complete(String finalAnswer) {
            completedAnswer = finalAnswer != null && !finalAnswer.isBlank() ? finalAnswer : answer.toString();
        }

        private String finalAnswer() {
            return completedAnswer == null || completedAnswer.isBlank() ? answer.toString() : completedAnswer;
        }

        private String persistableAnswer() {
            String value = finalAnswer().trim();
            return value.isBlank() ? "（空响应）" : value;
        }

        private double confidence() {
            return confidence;
        }

        private String answerMode() {
            return answerMode;
        }

        private List<ChatSourceDto> sources() {
            return sources;
        }
    }
}
