package org.sn.platform.ai.internal.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentToolCallLogRepository extends JpaRepository<AgentToolCallLogEntity, Long> {
    List<AgentToolCallLogEntity> findTop200ByRunIdOrderByIdAsc(String runId);
}

