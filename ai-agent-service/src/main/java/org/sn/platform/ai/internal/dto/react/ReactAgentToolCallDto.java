package org.sn.platform.ai.internal.dto.react;

import java.time.Instant;
import java.util.Map;

public record ReactAgentToolCallDto(
        String toolName,
        Map<String, Object> toolInput,
        String toolResult,
        Instant ts
) {
}
