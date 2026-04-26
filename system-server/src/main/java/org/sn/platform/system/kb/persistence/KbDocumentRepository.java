package org.sn.platform.system.kb.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;

public interface KbDocumentRepository extends JpaRepository<KbDocumentEntity, String> {

    boolean existsByDirectoryId(String directoryId);

    long countByDirectoryId(String directoryId);

    boolean existsByIdAndDirectoryId(String id, String directoryId);

    Optional<KbDocumentEntity> findTop1ByDirectoryIdAndStatusOrderByUpdatedAtDesc(String directoryId, String status);

    List<KbDocumentEntity> findTop100ByDirectoryIdOrderByUpdatedAtDesc(String directoryId);
}
