package org.sn.platform.chat.gateway.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationSessionRepository extends JpaRepository<ConversationSessionEntity, String> {
}

