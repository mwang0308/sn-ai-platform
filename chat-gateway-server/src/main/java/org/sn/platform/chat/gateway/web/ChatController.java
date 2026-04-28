package org.sn.platform.chat.gateway.web;

import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.core.ChatOrchestrator;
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

    public ChatController(ChatOrchestrator chatOrchestrator, SseEmitterRegistry sseEmitterRegistry) {
        this.chatOrchestrator = chatOrchestrator;
        this.sseEmitterRegistry = sseEmitterRegistry;
    }

    @PostMapping("/send")
    public ChatSendResponse send(@Valid @RequestBody ChatSendRequest request) {
        log.info("[ChatController] 收到聊天请求 sessionId={} userId={} knowledgeBaseId={} forceHuman={} inputType={} content={}",
                request.sessionId(), request.userId(), request.knowledgeBaseId(), request.forceHuman(), request.inputType(), trim(request.content(), 200));
        ChatSendResponse response = chatOrchestrator.handle(request);
        log.info("[ChatController] 聊天请求处理完成 sessionId={} intent={} ticketId={} confidence={} message={}",
                response.sessionId(), response.intent(), response.ticketId(), response.confidence(), trim(response.message(), 240));
        sseEmitterRegistry.send(response.sessionId(), "chat", response);
        return response;
    }

    @GetMapping(value = "/sse/{sessionId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sse(@PathVariable String sessionId) {
        log.info("[ChatController] 建立 SSE 订阅 sessionId={}", sessionId);
        return sseEmitterRegistry.register(sessionId);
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
