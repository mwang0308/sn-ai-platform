package org.sn.platform.ai.internal.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseCaseRepository extends JpaRepository<ExpenseCaseEntity, String> {
    Optional<ExpenseCaseEntity> findTop1BySessionIdOrderByUpdatedAtDesc(String sessionId);
    Optional<ExpenseCaseEntity> findTop1ByUserIdOrderByUpdatedAtDesc(String userId);
}
