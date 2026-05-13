package org.sn.platform.ai.internal.dto.react;
import jakarta.validation.constraints.NotBlank;

public record ReactAgentExecuteRequest(
        @NotBlank String question,
        String conversationId,
        String userId,
        String traceId,
        Integer maxSteps
) {
}
