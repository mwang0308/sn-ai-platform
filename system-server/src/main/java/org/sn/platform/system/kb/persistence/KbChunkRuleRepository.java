package org.sn.platform.system.kb.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbChunkRuleRepository extends JpaRepository<KbChunkRuleEntity, String> {

    Optional<KbChunkRuleEntity> findByIdAndDeletedFalse(String id);
}
