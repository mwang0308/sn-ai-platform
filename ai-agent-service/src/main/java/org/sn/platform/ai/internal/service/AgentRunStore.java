package org.sn.platform.ai.internal.service;

import java.util.List;
import java.util.Optional;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;

/**
 * Agent 执行记录存储（MVP：先内存，后续可切 MySQL）。
 */
public interface AgentRunStore {

    void save(AgentExecuteRequest request, AgentExecuteResponse response);

    Optional<AgentRunSnapshot> get(String runId);

    List<AgentRunSnapshot> latest(int limit);
}

