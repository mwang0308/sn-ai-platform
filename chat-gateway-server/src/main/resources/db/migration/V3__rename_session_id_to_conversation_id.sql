ALTER TABLE conversation_message
    DROP FOREIGN KEY fk_conversation_message_session_id;

ALTER TABLE conversation_session
    CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID';

ALTER TABLE conversation_message
    CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID';

ALTER TABLE conversation_trace
    CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID';

DROP INDEX idx_conversation_message_session_id ON conversation_message;
CREATE INDEX idx_conversation_message_conversation_id ON conversation_message (conversation_id);

DROP INDEX idx_conversation_trace_session_id ON conversation_trace;
CREATE INDEX idx_conversation_trace_conversation_id ON conversation_trace (conversation_id);

ALTER TABLE conversation_message
    ADD CONSTRAINT fk_conversation_message_conversation_id
        FOREIGN KEY (conversation_id) REFERENCES conversation_session (conversation_id) ON DELETE CASCADE;
