package org.sn.platform.ai.internal.dto;

import java.time.Instant;

public record ConversationSessionDto(
        String sessionId,
        String sceneType,
        String knowledgeBaseId,
        String title,
        String status,
        String lastMessagePreview,
        int messageCount,
        Instant updatedAt
) {
}
