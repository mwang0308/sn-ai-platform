package org.sn.platform.ai.internal.dto.react;

import java.util.List;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;

public record ReactAgentExecuteResponse(
        String runId,
        String finalAnswer,
        String errorMessage,
        boolean completed,
        String stopReason,
        int iterations,
        List<String> availableTools,
        List<ReactAgentToolCallDto> toolCalls,
        List<AgentStepLogDto> steps
) {
}
