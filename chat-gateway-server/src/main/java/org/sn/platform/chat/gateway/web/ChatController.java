package org.sn.platform.chat.gateway.web;

import jakarta.validation.Valid;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
import org.sn.platform.chat.gateway.persistence.ConversationLogService;
import org.sn.platform.chat.gateway.persistence.ConversationMessageEntity;
import org.sn.platform.chat.gateway.push.SseEmitterRegistry;
import org.sn.platform.chat.gateway.web.dto.ChatSendRequest;
import org.sn.platform.chat.gateway.web.dto.ChatSendResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatOrchestrator chatOrchestrator;
    private final SseEmitterRegistry sseEmitterRegistry;
    private final ConversationLogService conversationLogService;

    public ChatController(
            ChatOrchestrator chatOrchestrator,
            SseEmitterRegistry sseEmitterRegistry,
            ConversationLogService conversationLogService
    ) {
        this.chatOrchestrator = chatOrchestrator;
        this.sseEmitterRegistry = sseEmitterRegistry;
        this.conversationLogService = conversationLogService;
    }

    @PostMapping("/send")
    public ChatSendResponse send(@Valid @RequestBody ChatSendRequest request) {
        log.info("[ChatController] 收到聊天请求 conversationId={} userId={} knowledgeBaseId={} forceHuman={} inputType={} content={}",
                request.conversationId(), request.userId(), request.knowledgeBaseId(), request.forceHuman(), request.inputType(), trim(request.content(), 200));
        ChatSendResponse response = chatOrchestrator.handle(request);
        log.info("[ChatController] 聊天请求处理完成 conversationId={} intent={} ticketId={} confidence={} message={}",
                response.conversationId(), response.intent(), response.ticketId(), response.confidence(), trim(response.message(), 240));
        sseEmitterRegistry.send(response.conversationId(), "chat", response);
        return response;
    }

    @GetMapping(value = "/sse/{conversationId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sse(@PathVariable String conversationId) {
        log.info("[ChatController] 建立 SSE 订阅 conversationId={}", conversationId);
        return sseEmitterRegistry.register(conversationId);
    }

    @GetMapping("/sessions/{conversationId}/messages")
    public ChatHistoryResponse messages(@PathVariable String conversationId) {
        List<ChatHistoryMessage> messages = conversationLogService.loadMessages(conversationId).stream()
                .map(ChatHistoryMessage::from)
                .toList();
        return new ChatHistoryResponse(conversationId, messages);
    }

    public record ChatHistoryResponse(String conversationId, List<ChatHistoryMessage> messages) {
    }

    public record ChatHistoryMessage(
            Long id,
            String role,
            String sender,
            String content,
            String intent,
            String ticketId,
            Double confidence,
            String createdAt
    ) {
        static ChatHistoryMessage from(ConversationMessageEntity entity) {
            return new ChatHistoryMessage(
                    entity.getId(),
                    entity.getRole(),
                    entity.getSender(),
                    entity.getContent(),
                    entity.getIntent(),
                    entity.getTicketId(),
                    entity.getConfidence(),
                    entity.getCreatedAt() == null ? null : entity.getCreatedAt().toString()
            );
        }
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
