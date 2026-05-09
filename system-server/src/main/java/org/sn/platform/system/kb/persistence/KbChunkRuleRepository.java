package org.sn.platform.system.kb.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbChunkRuleRepository extends JpaRepository<KbChunkRuleEntity, String> {

    Optional<KbChunkRuleEntity> findByDocumentId(String documentId);

    Optional<KbChunkRuleEntity> findByDocumentIdAndDeletedFalse(String documentId);

    void deleteByDocumentId(String documentId);
}
