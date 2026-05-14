package org.sn.platform.chat.gateway.core;

import feign.RetryableException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.chat.gateway.internal.agent.AiAgentClient;
import org.sn.platform.chat.gateway.internal.agent.AgentActionType;
import org.sn.platform.chat.gateway.internal.agent.AgentExecuteRequest;
import org.sn.platform.chat.gateway.internal.agent.AgentExecuteResponse;
import org.sn.platform.chat.gateway.internal.agent.ChatInput;
import org.sn.platform.chat.gateway.internal.agent.IntentType;
import org.sn.platform.chat.gateway.internal.agent.NextAction;
import org.sn.platform.chat.gateway.internal.agent.RagSource;
import org.sn.platform.chat.gateway.internal.agent.RouteResult;
import org.sn.platform.chat.gateway.internal.system.CreateHumanTicketRequest;
import org.sn.platform.chat.gateway.internal.system.HotwordRecordRequest;
import org.sn.platform.chat.gateway.internal.system.SystemServerClient;
import org.sn.platform.chat.gateway.persistence.ConversationLogService;
import org.sn.platform.chat.gateway.web.dto.ChatSendRequest;
import org.sn.platform.chat.gateway.web.dto.ChatSendResponse;
import org.sn.platform.chat.gateway.web.dto.ChatSourceDto;
import org.springframework.stereotype.Service;

@Service
public class ChatOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(ChatOrchestrator.class);

    private final AiAgentClient aiAgentClient;
    private final SystemServerClient systemServerClient;
    private final ConversationLogService conversationLogService;

    public ChatOrchestrator(AiAgentClient aiAgentClient, SystemServerClient systemServerClient, ConversationLogService conversationLogService) {
        this.aiAgentClient = aiAgentClient;
        this.systemServerClient = systemServerClient;
        this.conversationLogService = conversationLogService;
    }

    public ChatSendResponse handle(ChatSendRequest request) {
        return handleInternal(request, true);
    }

    public ChatSendResponse handleAfterUserInputPersisted(ChatSendRequest request) {
        return handleInternal(request, false);
    }

    public RouteResult routeAfterPersistingUserInput(ChatSendRequest request) {
        String conversationId = normalizeConversationId(request.conversationId());
        String normalizedUserText = normalizeContent(request.content(), request.slotValues());
        persistUserInput(conversationId, request, normalizedUserText);
        return routeAgent(conversationId, request, normalizedUserText);
    }

    public void appendAiMessage(String conversationId, String message, String intent, String ticketId, Double confidence) {
        conversationLogService.appendMessage(
                conversationId,
                "AI",
                "AI",
                message,
                intent,
                ticketId,
                confidence
        );
    }

    private ChatSendResponse handleInternal(ChatSendRequest request, boolean persistUserInput) {
        String conversationId = normalizeConversationId(request.conversationId());
        String normalizedUserText = normalizeContent(request.content(), request.slotValues());
        log.info("[ChatOrchestrator] 开始处理聊天 conversationId={} userId={} knowledgeBaseId={} forceHuman={} inputType={} content={}",
                conversationId, request.userId(), request.knowledgeBaseId(), request.forceHuman(), request.inputType(), trim(normalizedUserText, 200));

        if (persistUserInput) {
            persistUserInput(conversationId, request, normalizedUserText);
        }
        AgentExecuteResponse exec = executeAgent(conversationId, request, normalizedUserText);
        log.info("[ChatOrchestrator] Agent 编排完成 conversationId={} intent={} nextAction={} confidence={} needHuman={} actionsCount={}",
                conversationId, exec.intent(), exec.nextAction(), exec.confidence(), exec.needHuman(),
                exec.actions() == null ? 0 : exec.actions().size());

        String ticketId = handleHumanTicketIfNeeded(conversationId, request, exec);
        ChatSendResponse response = buildResponse(conversationId, exec, ticketId);

        conversationLogService.appendMessage(conversationId, "AI", "AI", response.message(), response.intent(), response.ticketId(), response.confidence());
        log.info("[ChatOrchestrator] 聊天处理结束 conversationId={} intent={} ticketId={} confidence={} message={}",
                response.conversationId(), response.intent(), response.ticketId(), response.confidence(), trim(response.message(), 240));
        return response;
    }

    public ChatSessionStatus getStatus(String conversationId) {
        return conversationLogService.getStatus(conversationId);
    }

    public void markInHuman(String conversationId) {
        // 顾问接入后，把会话状态切为 IN_HUMAN，后续用户消息默认走“桥接转发”，不再走 Agent。
        conversationLogService.updateStatus(conversationId, ChatSessionStatus.IN_HUMAN);
    }

    public void markActive(String conversationId) {
        // 结单后把会话恢复为 ACTIVE（MVP 策略：后续用户继续提问则重新走 Agent）。
        conversationLogService.updateStatus(conversationId, ChatSessionStatus.ACTIVE);
    }

    private void persistUserInput(String conversationId, ChatSendRequest request, String normalizedUserText) {
        conversationLogService.ensureSession(conversationId, request.userId(), request.knowledgeBaseId(), ChatSessionStatus.ACTIVE);
        recordHotword(request.content(), conversationId);
        conversationLogService.appendMessage(conversationId, "USER", request.userId(), normalizedUserText, null, null, null);
    }

    private void recordHotword(String content, String conversationId) {
        if (content == null || content.isBlank()) {
            return;
        }
        try {
            systemServerClient.recordHotword(new HotwordRecordRequest(content, null));
        } catch (Exception ex) {
            log.warn("[ChatOrchestrator] 热词记录失败 conversationId={} error={}", conversationId, ex.getMessage(), ex);
        }
    }

    private AgentExecuteResponse executeAgent(String conversationId, ChatSendRequest request, String normalizedUserText) {
        ChatInput input = buildChatInput(conversationId, request, normalizedUserText);
        try {
            return aiAgentClient.execute(new AgentExecuteRequest(input));
        } catch (RetryableException ex) {
            log.warn("[ChatOrchestrator] 调用 ai-agent-service 超时 conversationId={} userId={} error={}",
                    conversationId, request.userId(), ex.getMessage(), ex);
            return agentUnavailableResponse(
                    "AI 服务响应超时，请稍后重试；如果问题紧急，可以点击转人工。",
                    "AI_AGENT_TIMEOUT"
            );
        } catch (Exception ex) {
            log.warn("[ChatOrchestrator] 调用 ai-agent-service 失败 conversationId={} userId={} error={}",
                    conversationId, request.userId(), ex.getMessage(), ex);
            return agentUnavailableResponse(
                    "AI 服务暂时不可用，请稍后重试；如果问题紧急，可以点击转人工。",
                    "AI_AGENT_UNAVAILABLE"
            );
        }
    }

    private RouteResult routeAgent(String conversationId, ChatSendRequest request, String normalizedUserText) {
        ChatInput input = buildChatInput(conversationId, request, normalizedUserText);
        try {
            return aiAgentClient.route(input);
        } catch (Exception ex) {
            log.warn("[ChatOrchestrator] 调用 ai-agent-service route 失败 conversationId={} userId={} error={}",
                    conversationId, request.userId(), ex.getMessage(), ex);
            return new RouteResult(
                    IntentType.GENERAL_QA,
                    0.0,
                    "AI_AGENT_ROUTE_UNAVAILABLE",
                    List.of(),
                    NextAction.ANSWER_WITH_RAG
            );
        }
    }

    private ChatInput buildChatInput(String conversationId, ChatSendRequest request, String normalizedUserText) {
        return new ChatInput(
                request.inputType(),
                normalizedUserText,
                conversationId,
                request.userId(),
                request.knowledgeBaseId(),
                request.traceId(),
                request.slotValues(),
                request.forceHuman()
        );
    }

    private AgentExecuteResponse agentUnavailableResponse(String message, String errorCode) {
        return new AgentExecuteResponse(
                "RUN-" + UUID.randomUUID(),
                IntentType.GENERAL_QA,
                NextAction.ASK_CLARIFYING_QUESTION,
                0.0,
                message,
                List.of(),
                "ERROR",
                true,
                "请稍后重试或转人工。",
                List.of(),
                List.of(),
                Map.of("errorCode", errorCode),
                List.of()
        );
    }

    private String handleHumanTicketIfNeeded(String conversationId, ChatSendRequest request, AgentExecuteResponse exec) {
        if (!shouldCreateHumanTicket(exec)) {
            return null;
        }
        conversationLogService.updateStatus(conversationId, ChatSessionStatus.WAITING_HUMAN);
        var ticket = systemServerClient.createHumanTicket(new CreateHumanTicketRequest(
                conversationId,
                request.userId(),
                request.content()
        ));
        String ticketId = ticket == null ? null : ticket.ticketId();
        log.info("[ChatOrchestrator] 已创建转人工工单 conversationId={} ticketId={}", conversationId, ticketId);
        return ticketId;
    }

    private boolean shouldCreateHumanTicket(AgentExecuteResponse exec) {
        return exec != null && exec.actions() != null && exec.actions().stream()
                .anyMatch(a -> a != null && a.type() == AgentActionType.CREATE_HUMAN_TICKET);
    }

    private ChatSendResponse buildResponse(String conversationId, AgentExecuteResponse exec, String ticketId) {
        List<ChatSourceDto> sources = exec.sources() == null ? List.of() : exec.sources().stream()
                .map(this::toChatSource)
                .toList();
        return new ChatSendResponse(
                conversationId,
                exec.intent() == null ? IntentType.GENERAL_QA.name() : exec.intent().name(),
                exec.message(),
                sources,
                exec.answerMode(),
                ticketId,
                exec.confidence(),
                exec.requiredSlots(),
                exec.interaction()
        );
    }

    private ChatSourceDto toChatSource(RagSource source) {
        return new ChatSourceDto(source.sourceName(), source.chunkText(), source.pageNo());
    }

    private static String normalizeConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return "S-" + UUID.randomUUID();
        }
        return conversationId.trim();
    }

    private static String normalizeContent(String content, Map<String, Object> slotValues) {
        if (content != null && !content.isBlank()) {
            return content.trim();
        }
        if (slotValues == null || slotValues.isEmpty()) {
            return "继续处理当前流程";
        }
        return "用户提交了结构化补参：" + slotValues;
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
