package org.sn.platform.ai.internal.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentStepLogRepository extends JpaRepository<AgentStepLogEntity, Long> {
    List<AgentStepLogEntity> findByRunIdOrderByStepNoAsc(String runId);
}

