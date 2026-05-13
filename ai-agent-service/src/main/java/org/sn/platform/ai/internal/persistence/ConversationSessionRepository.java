package org.sn.platform.ai.internal.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationSessionRepository extends JpaRepository<ConversationSessionEntity, Long> {

    Optional<ConversationSessionEntity> findByConversationIdAndDeletedFalse(String conversationId);

    List<ConversationSessionEntity> findTop20BySceneTypeAndDeletedFalseOrderByUpdatedAtDesc(String sceneType);

    List<ConversationSessionEntity> findTop20BySceneTypeAndKnowledgeBaseIdAndDeletedFalseOrderByUpdatedAtDesc(
            String sceneType,
            String knowledgeBaseId
    );

    List<ConversationSessionEntity> findTop5ByUserIdAndDeletedFalseOrderByUpdatedAtDesc(String userId);
}
