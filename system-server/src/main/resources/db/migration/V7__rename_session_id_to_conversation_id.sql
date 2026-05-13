ALTER TABLE human_ticket
    CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID';

DROP INDEX idx_human_ticket_session_id ON human_ticket;
CREATE INDEX idx_human_ticket_conversation_id ON human_ticket (conversation_id);
