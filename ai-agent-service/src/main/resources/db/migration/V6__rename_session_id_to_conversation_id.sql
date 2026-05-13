ALTER TABLE agent_run
    CHANGE COLUMN session_id conversation_id VARCHAR(64) COMMENT '会话ID';

DROP INDEX idx_agent_run_session_id ON agent_run;
CREATE INDEX idx_agent_run_conversation_id ON agent_run (conversation_id);

ALTER TABLE expense_case
    CHANGE COLUMN session_id conversation_id VARCHAR(64) COMMENT '会话ID';

DROP INDEX idx_expense_case_session_id ON expense_case;
CREATE INDEX idx_expense_case_conversation_id ON expense_case (conversation_id);

ALTER TABLE conversation_message
    DROP FOREIGN KEY fk_conversation_message_session_id;

ALTER TABLE conversation_session
    DROP INDEX uk_conversation_session_session_id,
    CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    ADD CONSTRAINT uk_conversation_session_conversation_id UNIQUE (conversation_id);

ALTER TABLE conversation_message
    CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT '会话ID';

DROP INDEX idx_conversation_message_session_no ON conversation_message;
CREATE INDEX idx_conversation_message_conversation_no ON conversation_message (conversation_id, message_no);

ALTER TABLE conversation_message
    ADD CONSTRAINT fk_conversation_message_conversation_id
        FOREIGN KEY (conversation_id) REFERENCES conversation_session (conversation_id) ON DELETE CASCADE;
