package org.sn.platform.ai.internal.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.ConversationHistoryDto;
import org.sn.platform.ai.internal.dto.ConversationSessionDto;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagStreamEvent;
import org.sn.platform.ai.internal.service.ConversationHistoryService;
import org.sn.platform.ai.internal.service.RagAgentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/admin/rag")
public class AdminRagController {

    private static final Logger log = LoggerFactory.getLogger(AdminRagController.class);

    private final RagAgentService ragAgentService;
    private final ConversationHistoryService conversationHistoryService;
    private final ObjectMapper objectMapper;

    public AdminRagController(
            RagAgentService ragAgentService,
            ConversationHistoryService conversationHistoryService,
            ObjectMapper objectMapper
    ) {
        this.ragAgentService = ragAgentService;
        this.conversationHistoryService = conversationHistoryService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/sessions")
    public List<ConversationSessionDto> listSessions(@RequestParam(required = false) String knowledgeBaseId) {
        return conversationHistoryService.listKbQaSessions(knowledgeBaseId);
    }

    @GetMapping("/sessions/{conversationId}/messages")
    public ConversationHistoryDto loadConversation(@PathVariable String conversationId) {
        return conversationHistoryService.loadConversation(conversationId);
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
                log.warn("[AdminRagController] 流式问答执行失败 conversationId={} error={}",
                        request == null ? null : request.conversationId(),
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
            log.warn("[AdminRagController] SSE 发送失败 conversationId={} eventType={} error={}",
                    event == null ? null : event.conversationId(),
                    event == null ? null : event.type(),
                    ex.getMessage());
            emitter.completeWithError(ex);
        }
    }
}
