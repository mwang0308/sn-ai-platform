package org.sn.platform.ai.internal.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagStreamEvent;
import org.sn.platform.ai.internal.service.RagAgentService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/admin/rag")
public class AdminRagController {

    private static final Logger log = LoggerFactory.getLogger(AdminRagController.class);

    private final RagAgentService ragAgentService;
    private final ObjectMapper objectMapper;

    public AdminRagController(RagAgentService ragAgentService, ObjectMapper objectMapper) {
        this.ragAgentService = ragAgentService;
        this.objectMapper = objectMapper;
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody RagAnswerRequest request) {
        SseEmitter emitter = new SseEmitter(0L);
        Thread.startVirtualThread(() -> {
            try {
                ragAgentService.streamAnswer(
                        request,
                        event -> sendEvent(emitter, event),
                        emitter::complete
                );
            } catch (Exception ex) {
                log.warn("[AdminRagController] 流式问答执行失败 sessionId={} error={}",
                        request == null ? null : request.sessionId(),
                        ex.getMessage());
                emitter.completeWithError(ex);
            }
        });
        return emitter;
    }

    private void sendEvent(SseEmitter emitter, RagStreamEvent event) {
        try {
            emitter.send(SseEmitter.event()
                    .name(event.type() == null ? "message" : event.type())
                    .data(objectMapper.writeValueAsString(event)));
        } catch (IOException ex) {
            log.warn("[AdminRagController] SSE 发送失败 sessionId={} eventType={} error={}",
                    event == null ? null : event.sessionId(),
                    event == null ? null : event.type(),
                    ex.getMessage());
            emitter.completeWithError(ex);
        }
    }
}
