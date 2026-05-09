package org.sn.platform.ai.internal.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessageEntity, Long> {

    List<ConversationMessageEntity> findBySessionIdAndDeletedFalseOrderByMessageNoAscIdAsc(String sessionId);

    Optional<ConversationMessageEntity> findTop1BySessionIdAndDeletedFalseOrderByMessageNoDescIdDesc(String sessionId);
}
