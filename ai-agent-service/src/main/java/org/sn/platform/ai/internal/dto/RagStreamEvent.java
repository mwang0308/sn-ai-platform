package org.sn.platform.ai.internal.dto;

import java.util.List;

/**
 * RAG 流式问答事件。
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
