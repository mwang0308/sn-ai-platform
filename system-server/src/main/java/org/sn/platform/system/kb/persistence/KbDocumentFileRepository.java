package org.sn.platform.system.kb.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface KbDocumentFileRepository extends JpaRepository<KbDocumentFileEntity, Long> {

    Optional<KbDocumentFileEntity> findTop1ByDocumentIdOrderByIdDesc(String documentId);

    List<KbDocumentFileEntity> findAllByDocumentIdOrderByIdDesc(String documentId);

    @Query(
            value = """
                    SELECT COUNT(1)
                    FROM kb_document_file f
                    JOIN kb_document d ON d.id = f.document_id
                    WHERE d.directory_id = :directoryId
                      AND f.sha256 = :sha256
                    """,
            nativeQuery = true
    )
    long countByDirectoryIdAndSha256(@Param("directoryId") String directoryId, @Param("sha256") String sha256);
}
