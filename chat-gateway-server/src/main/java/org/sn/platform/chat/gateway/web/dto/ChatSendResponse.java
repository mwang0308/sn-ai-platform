package org.sn.platform.chat.gateway.web.dto;

import java.util.List;
import java.util.Map;

/**
 * 网关返回给前端的消息响应（REST）。
 */
public record ChatSendResponse(
        /** 会话 ID。 */
        String conversationId,
        /** 意图类型（与 Router intent 对齐）。 */
        String intent,
        /** 回复消息（AI 或系统提示）。 */
        String message,
        /** 溯源列表（RAG 时返回）。 */
        List<ChatSourceDto> sources,
        /** 回答模式：KB_HIT / KB_MISS_LLM_FALLBACK / LLM_ONLY（仅普通问答时有值）。 */
        String answerMode,
        /** 人工工单 ID（转人工时返回）。 */
        String ticketId,
        /** 置信度（0~1）。 */
        double confidence,
        /** 缺失槽位（需要前端表单补齐时使用）。 */
        List<String> requiredSlots,
        /** 结构化交互负载（例如表单字段定义/校验错误）。 */
        Map<String, Object> interaction
) {
}
