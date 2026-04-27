package org.sn.platform.system.kb.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbChunkRepository extends JpaRepository<KbChunkEntity, String> {

    boolean existsByDocumentIdAndDeletedFalse(String documentId);

    long countByDocumentIdAndDeletedFalse(String documentId);

    List<KbChunkEntity> findByDocumentIdAndDeletedFalseOrderByChunkOrderAscCreatedAtAsc(String documentId);

    List<KbChunkEntity> findTop50ByDocumentIdAndDeletedFalseOrderByChunkOrderAscCreatedAtAsc(String documentId);

    void deleteByDocumentId(String documentId);
}
