package org.sn.platform.chat.gateway.ws;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.sn.platform.chat.gateway.web.dto.ChatSourceDto;

/**
 * WebSocket 出站消息（网关推给前端/顾问）。
 * <p>
 * 设计原则：尽量与 REST 返回结构对齐（intent/ticketId/sources/confidence），便于前端统一处理。
 */
public record WsOutboundMessage(
        /** 消息类型：CHAT/SYSTEM/ERROR/FORM_REQUEST。 */
        WsMessageType type,
        /** 会话 ID。 */
        String conversationId,
        /** 发送方角色（用于前端渲染）。 */
        WsRole role,
        /** 展示用标题：如“用户”“AI”“顾问”“system”。 */
        String title,
        /** 消息内容。 */
        String content,
        /** 意图类型（可选）。 */
        String intent,
        /** 回答模式：KB_HIT / KB_MISS_LLM_FALLBACK / LLM_ONLY（仅普通问答时有值）。 */
        String answerMode,
        /** 工单 ID（转人工时）。 */
        String ticketId,
        /** 置信度（可选）。 */
        double confidence,
        /** 溯源列表（RAG 时）。 */
        List<ChatSourceDto> sources,
        /** 结构化扩展负载（例如缺失槽位表单定义）。 */
        Map<String, Object> payload,
        /** 服务端时间戳。 */
        Instant ts
) {
}
