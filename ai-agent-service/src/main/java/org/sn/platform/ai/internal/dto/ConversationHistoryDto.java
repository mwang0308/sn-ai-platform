package org.sn.platform.ai.internal.dto;

import java.util.List;

public record ConversationHistoryDto(
        ConversationSessionDto session,
        List<ConversationMessageDto> messages
) {
}
