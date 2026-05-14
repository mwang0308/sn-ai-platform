package org.sn.platform.chat.gateway.internal.agent;

import java.util.List;

/**
 * RAG 流式问答事件（网关侧 DTO）。
 */
public record RagStreamEvent(
        String type,
        String conversationId,
        String knowledgeBaseId,
        String message,
        String delta,
        String answer,
        Double confidence,
        Boolean needHuman,
        String answerMode,
        List<RagSource> sources
) {
}
