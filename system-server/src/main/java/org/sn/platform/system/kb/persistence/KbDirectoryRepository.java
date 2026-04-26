package org.sn.platform.system.kb.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KbDirectoryRepository extends JpaRepository<KbDirectoryEntity, String> {

    List<KbDirectoryEntity> findAllByDeletedFalse();

    Optional<KbDirectoryEntity> findByIdAndDeletedFalse(String id);

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);
}
