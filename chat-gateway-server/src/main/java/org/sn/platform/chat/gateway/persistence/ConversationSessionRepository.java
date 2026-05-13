package org.sn.platform.chat.gateway.persistence;

import java.time.Instant;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationSessionRepository extends JpaRepository<ConversationSessionEntity, String> {

    @Modifying
    @Query(value = """
            insert into conversation_session (
                conversation_id,
                user_id,
                knowledge_base_id,
                status,
                created_at,
                updated_at
            ) values (
                :conversationId,
                :userId,
                :knowledgeBaseId,
                :status,
                :createdAt,
                :updatedAt
            )
            on duplicate key update
                user_id = case
                    when :userId is null or :userId = '' then user_id
                    else :userId
                end,
                knowledge_base_id = case
                    when :knowledgeBaseId is null or :knowledgeBaseId = '' then knowledge_base_id
                    else :knowledgeBaseId
                end,
                status = :status,
                updated_at = :updatedAt
            """, nativeQuery = true)
    void upsertSession(
            @Param("conversationId") String conversationId,
            @Param("userId") String userId,
            @Param("knowledgeBaseId") String knowledgeBaseId,
            @Param("status") String status,
            @Param("createdAt") Instant createdAt,
            @Param("updatedAt") Instant updatedAt
    );
}
