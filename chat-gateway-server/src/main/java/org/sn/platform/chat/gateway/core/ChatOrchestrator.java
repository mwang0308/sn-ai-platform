package org.sn.platform.chat.gateway.core;

import java.time.Instant;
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
import org.sn.platform.chat.gateway.internal.agent.RagAnswerRequest;
import org.sn.platform.chat.gateway.internal.agent.RagAnswerResponse;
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
        // sessionId 为空就生成一个，保证后续 WS/SSE/REST 都能用同一个会话标识串起来。
        String sessionId = normalizeSessionId(request.sessionId());
        String normalizedUserText = normalizeContent(request.content(), request.slotValues());
        log.info("[ChatOrchestrator] 开始处理聊天 sessionId={} userId={} knowledgeBaseId={} forceHuman={} inputType={} content={}",
                sessionId, request.userId(), request.knowledgeBaseId(), request.forceHuman(), request.inputType(), trim(normalizedUserText, 200));
        // 会话落库（MVP：先持久化 session 元信息与状态）
        conversationLogService.ensureSession(sessionId, request.userId(), request.knowledgeBaseId(), ChatSessionStatus.ACTIVE);

        // 热词记录：MVP 先做“记录 + 查询”，这里 best-effort，失败不影响聊天主流程。
        try {
            if (request.content() != null && !request.content().isBlank()) {
                systemServerClient.recordHotword(new HotwordRecordRequest(request.content(), null));
            }
        } catch (Exception ignored) {
            log.warn("[ChatOrchestrator] 热词记录失败 sessionId={} error={}", sessionId, ignored.getMessage());
        }

        // 用户消息落库
        conversationLogService.appendMessage(sessionId, "USER", request.userId(), normalizedUserText, null, null, null);

        // 多 Agent 统一编排：网关只调一个接口，避免自己拼多段调用逻辑。
        AgentExecuteResponse exec = aiAgentClient.execute(new AgentExecuteRequest(new ChatInput(
                request.inputType(),
                normalizedUserText,
                sessionId,
                request.userId(),
                request.knowledgeBaseId(),
                request.traceId(),
                request.slotValues(),
                request.forceHuman()
        )));
        log.info("[ChatOrchestrator] Agent 编排完成 sessionId={} intent={} nextAction={} confidence={} needHuman={} actionsCount={}",
                sessionId, exec.intent(), exec.nextAction(), exec.confidence(), exec.needHuman(),
                exec.actions() == null ? 0 : exec.actions().size());

        List<ChatSourceDto> sources = exec.sources() == null ? List.of() : exec.sources().stream()
                .map(this::toChatSource)
                .toList();

        String ticketId = null;
        boolean needCreateTicket = exec.actions() != null && exec.actions().stream()
                .anyMatch(a -> a != null && a.type() == AgentActionType.CREATE_HUMAN_TICKET);
        if (needCreateTicket) {
            conversationLogService.updateStatus(sessionId, ChatSessionStatus.WAITING_HUMAN);
            var ticket = systemServerClient.createHumanTicket(new CreateHumanTicketRequest(
                    sessionId,
                    request.userId(),
                    request.content()
            ));
            ticketId = ticket == null ? null : ticket.ticketId();
            log.info("[ChatOrchestrator] 已创建转人工工单 sessionId={} ticketId={}", sessionId, ticketId);
        }

        ChatSendResponse response = new ChatSendResponse(
                sessionId,
                exec.intent() == null ? IntentType.GENERAL_QA.name() : exec.intent().name(),
                exec.message(),
                sources,
                ticketId,
                exec.confidence(),
                exec.requiredSlots(),
                exec.interaction()
        );

        // AI 消息落库（包含 intent/ticket/confidence）
        conversationLogService.appendMessage(sessionId, "AI", "AI", response.message(), response.intent(), response.ticketId(), response.confidence());
        log.info("[ChatOrchestrator] 聊天处理结束 sessionId={} intent={} ticketId={} confidence={} message={}",
                response.sessionId(), response.intent(), response.ticketId(), response.confidence(), trim(response.message(), 240));
        return response;
    }

    public ChatSessionStatus getStatus(String sessionId) {
        return conversationLogService.getStatus(sessionId);
    }

    public void markInHuman(String sessionId) {
        // 顾问接入后，把会话状态切为 IN_HUMAN，后续用户消息默认走“桥接转发”，不再走 Agent。
        conversationLogService.updateStatus(sessionId, ChatSessionStatus.IN_HUMAN);
    }

    public void markActive(String sessionId) {
        // 结单后把会话恢复为 ACTIVE（MVP 策略：后续用户继续提问则重新走 Agent）。
        conversationLogService.updateStatus(sessionId, ChatSessionStatus.ACTIVE);
    }

    private ChatSourceDto toChatSource(RagSource source) {
        return new ChatSourceDto(source.sourceName(), source.chunkText(), source.pageNo());
    }

    private static String normalizeSessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return "S-" + UUID.randomUUID();
        }
        return sessionId.trim();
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
