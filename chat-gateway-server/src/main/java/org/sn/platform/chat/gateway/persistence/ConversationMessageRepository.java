package org.sn.platform.chat.gateway.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessageEntity, Long> {
    List<ConversationMessageEntity> findTop200ByConversationIdOrderByCreatedAtAsc(String conversationId);
}

