package org.sn.platform.system.kb.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbDocumentSegmentRepository extends JpaRepository<KbDocumentSegmentEntity, Long> {

    List<KbDocumentSegmentEntity> findTop50ByDocumentIdAndDeletedFalseOrderBySegNoAsc(String documentId);

    List<KbDocumentSegmentEntity> findTop200ByDocumentIdAndDeletedFalseOrderBySegNoAsc(String documentId);

    List<KbDocumentSegmentEntity> findByDocumentIdAndDeletedFalseOrderBySegNoAsc(String documentId);

    void deleteByDocumentId(String documentId);
}
