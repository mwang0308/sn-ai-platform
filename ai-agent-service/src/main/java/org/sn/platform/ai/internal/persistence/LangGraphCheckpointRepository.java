package org.sn.platform.ai.internal.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LangGraphCheckpointRepository extends JpaRepository<LangGraphCheckpointEntity, String> {
}
