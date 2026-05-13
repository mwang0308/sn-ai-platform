package org.sn.platform.ai.internal.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseCaseRepository extends JpaRepository<ExpenseCaseEntity, String> {
    Optional<ExpenseCaseEntity> findTop1ByConversationIdOrderByUpdatedAtDesc(String conversationId);
    Optional<ExpenseCaseEntity> findTop1ByUserIdOrderByUpdatedAtDesc(String userId);
}
