package org.sn.platform.ai.internal.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRunRepository extends JpaRepository<AgentRunEntity, Long> {
    Optional<AgentRunEntity> findByRunId(String runId);
    List<AgentRunEntity> findTop100ByOrderByCreatedAtDesc();
}

