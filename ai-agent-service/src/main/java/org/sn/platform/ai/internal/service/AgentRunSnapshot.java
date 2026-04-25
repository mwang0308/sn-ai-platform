package org.sn.platform.ai.internal.service;

import java.time.Instant;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;

public record AgentRunSnapshot(
        String runId,
        Instant createdAt,
        AgentExecuteRequest request,
        AgentExecuteResponse response
) {
}

