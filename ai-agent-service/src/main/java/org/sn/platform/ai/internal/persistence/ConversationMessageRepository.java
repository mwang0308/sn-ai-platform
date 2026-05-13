package org.sn.platform.ai.internal.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessageEntity, Long> {

    List<ConversationMessageEntity> findByConversationIdAndDeletedFalseOrderByMessageNoAscIdAsc(String conversationId);

    List<ConversationMessageEntity> findTop12ByConversationIdAndDeletedFalseOrderByMessageNoDescIdDesc(String conversationId);

    Optional<ConversationMessageEntity> findTop1ByConversationIdAndDeletedFalseOrderByMessageNoDescIdDesc(String conversationId);
}
