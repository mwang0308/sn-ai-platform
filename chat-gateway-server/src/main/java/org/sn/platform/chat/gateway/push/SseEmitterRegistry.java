package org.sn.platform.chat.gateway.push;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 连接注册表：集中管理每个 conversationId 对应的 SseEmitter，便于在多个 Controller/Service 中推送事件。
 */
@Component
public class SseEmitterRegistry {

    private final Map<String, SseEmitter> emitters = new ConcurrentHashMap<>();

    public SseEmitter register(String conversationId) {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.put(conversationId, emitter);
        emitter.onCompletion(() -> emitters.remove(conversationId));
        emitter.onTimeout(() -> emitters.remove(conversationId));
        emitter.onError((e) -> emitters.remove(conversationId));
        return emitter;
    }

    public void send(String conversationId, String eventName, Object payload) {
        SseEmitter emitter = emitters.get(conversationId);
        if (emitter == null) {
            return;
        }
        try {
            emitter.send(SseEmitter.event().name(eventName).data(payload));
        } catch (IOException ex) {
            emitters.remove(conversationId);
        }
    }
}

