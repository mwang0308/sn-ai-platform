package org.sn.platform.system.kb.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbPublishTaskRepository extends JpaRepository<KbPublishTaskEntity, String> {
    List<KbPublishTaskEntity> findTop50ByOrderByCreatedAtDesc();
}

