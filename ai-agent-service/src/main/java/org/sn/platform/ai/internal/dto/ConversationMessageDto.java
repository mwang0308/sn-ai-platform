package org.sn.platform.ai.internal.dto;

import java.time.Instant;
import java.util.List;

public record ConversationMessageDto(
        String id,
        int messageNo,
        String role,
        String messageType,
        String contentFormat,
        String content,
        String status,
        String question,
        List<RagSource> sources,
        Double confidence,
        Boolean needHuman,
        Instant createdAt
) {
}
