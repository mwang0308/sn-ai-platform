package org.sn.platform.chat.gateway.web;

import jakarta.validation.Valid;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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

    private final ChatOrchestrator chatOrchestrator;
    private final SseEmitterRegistry sseEmitterRegistry;

    public ChatController(ChatOrchestrator chatOrchestrator, SseEmitterRegistry sseEmitterRegistry) {
        this.chatOrchestrator = chatOrchestrator;
        this.sseEmitterRegistry = sseEmitterRegistry;
    }

    @PostMapping("/send")
    public ChatSendResponse send(@Valid @RequestBody ChatSendRequest request) {
        ChatSendResponse response = chatOrchestrator.handle(request);
        sseEmitterRegistry.send(response.sessionId(), "chat", response);
        return response;
    }

    @GetMapping(value = "/sse/{sessionId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sse(@PathVariable String sessionId) {
        return sseEmitterRegistry.register(sessionId);
    }
}
