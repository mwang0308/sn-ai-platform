package org.sn.platform.chat.gateway.core;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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

    private final AiAgentClient aiAgentClient;
    private final SystemServerClient systemServerClient;
    private final ConversationLogService conversationLogService;

    /**
     * MVP 阶段：用内存保存会话状态。
     * <p>
     * 正式版建议迁移到 Redis/MySQL（文档里也提到会话缓存、幂等控制等），否则服务重启会丢状态。
     */
    private final Map<String, ChatSession> sessions = new ConcurrentHashMap<>();

    public ChatOrchestrator(AiAgentClient aiAgentClient, SystemServerClient systemServerClient, ConversationLogService conversationLogService) {
        this.aiAgentClient = aiAgentClient;
        this.systemServerClient = systemServerClient;
        this.conversationLogService = conversationLogService;
    }

    public ChatSendResponse handle(ChatSendRequest request) {
        // sessionId 为空就生成一个，保证后续 WS/SSE/REST 都能用同一个会话标识串起来。
        String sessionId = normalizeSessionId(request.sessionId());
        sessions.putIfAbsent(sessionId, new ChatSession(sessionId, Instant.now(), ChatSessionStatus.ACTIVE));
        // 会话落库（MVP：先持久化 session 元信息与状态）
        conversationLogService.ensureSession(sessionId, request.userId(), request.knowledgeBaseId(), ChatSessionStatus.ACTIVE);

        // 热词记录：MVP 先做“记录 + 查询”，这里 best-effort，失败不影响聊天主流程。
        try {
            systemServerClient.recordHotword(new HotwordRecordRequest(request.content(), null));
        } catch (Exception ignored) {
            // ignore
        }

        // 用户消息落库
        conversationLogService.appendMessage(sessionId, "USER", request.userId(), request.content(), null, null, null);

        // 多 Agent 统一编排：网关只调一个接口，避免自己拼多段调用逻辑。
        AgentExecuteResponse exec = aiAgentClient.execute(new AgentExecuteRequest(new ChatInput(
                request.inputType(),
                request.content(),
                sessionId,
                request.userId(),
                request.knowledgeBaseId(),
                request.traceId(),
                request.forceHuman()
        )));

        List<ChatSourceDto> sources = exec.sources() == null ? List.of() : exec.sources().stream()
                .map(this::toChatSource)
                .toList();

        String ticketId = null;
        boolean needCreateTicket = exec.actions() != null && exec.actions().stream()
                .anyMatch(a -> a != null && a.type() == AgentActionType.CREATE_HUMAN_TICKET);
        if (needCreateTicket) {
            sessions.put(sessionId, new ChatSession(sessionId, Instant.now(), ChatSessionStatus.WAITING_HUMAN));
            conversationLogService.updateStatus(sessionId, ChatSessionStatus.WAITING_HUMAN);
            var ticket = systemServerClient.createHumanTicket(new CreateHumanTicketRequest(
                    sessionId,
                    request.userId(),
                    request.content()
            ));
            ticketId = ticket == null ? null : ticket.ticketId();
        }

        ChatSendResponse response = new ChatSendResponse(
                sessionId,
                exec.intent() == null ? IntentType.GENERAL_QA.name() : exec.intent().name(),
                exec.message(),
                sources,
                ticketId,
                exec.confidence()
        );

        // AI 消息落库（包含 intent/ticket/confidence）
        conversationLogService.appendMessage(sessionId, "AI", "AI", response.message(), response.intent(), response.ticketId(), response.confidence());
        return response;
    }

    public ChatSessionStatus getStatus(String sessionId) {
        ChatSession session = sessions.get(sessionId);
        return session == null ? ChatSessionStatus.ACTIVE : session.status();
    }

    public void markInHuman(String sessionId) {
        // 顾问接入后，把会话状态切为 IN_HUMAN，后续用户消息默认走“桥接转发”，不再走 Agent。
        sessions.put(sessionId, new ChatSession(sessionId, Instant.now(), ChatSessionStatus.IN_HUMAN));
        conversationLogService.updateStatus(sessionId, ChatSessionStatus.IN_HUMAN);
    }

    public void markActive(String sessionId) {
        // 结单后把会话恢复为 ACTIVE（MVP 策略：后续用户继续提问则重新走 Agent）。
        sessions.put(sessionId, new ChatSession(sessionId, Instant.now(), ChatSessionStatus.ACTIVE));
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

    private record ChatSession(String sessionId, Instant createdAt, ChatSessionStatus status) {
    }
}
