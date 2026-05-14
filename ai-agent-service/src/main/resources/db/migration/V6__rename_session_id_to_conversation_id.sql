-- ai-agent-service: rename legacy session_id columns to conversation_id.
-- This script is idempotent because Spring SQL init is configured to run on every startup.

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND column_name = 'session_id'
);
SET @stmt := IF(@col_exists > 0, 'ALTER TABLE agent_run CHANGE COLUMN session_id conversation_id VARCHAR(64) COMMENT ''会话ID''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND index_name = 'idx_agent_run_session_id'
);
SET @stmt := IF(@idx_exists > 0, 'DROP INDEX idx_agent_run_session_id ON agent_run', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND index_name = 'idx_agent_run_conversation_id'
);
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND column_name = 'conversation_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_agent_run_conversation_id ON agent_run (conversation_id)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'session_id'
);
SET @stmt := IF(@col_exists > 0, 'ALTER TABLE expense_case CHANGE COLUMN session_id conversation_id VARCHAR(64) COMMENT ''会话ID''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND index_name = 'idx_expense_case_session_id'
);
SET @stmt := IF(@idx_exists > 0, 'DROP INDEX idx_expense_case_session_id ON expense_case', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND index_name = 'idx_expense_case_conversation_id'
);
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'conversation_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_expense_case_conversation_id ON expense_case (conversation_id)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @fk_exists := (
    SELECT COUNT(1) FROM information_schema.referential_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND constraint_name = 'fk_conversation_message_session_id'
);
SET @stmt := IF(@fk_exists > 0, 'ALTER TABLE conversation_message DROP FOREIGN KEY fk_conversation_message_session_id', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND column_name = 'session_id'
);
SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND index_name = 'uk_conversation_session_session_id'
);
SET @stmt := CASE
    WHEN @col_exists > 0 AND @idx_exists > 0 THEN 'ALTER TABLE conversation_session DROP INDEX uk_conversation_session_session_id, CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID'''
    WHEN @col_exists > 0 THEN 'ALTER TABLE conversation_session CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID'''
    ELSE 'DO 0'
END;
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND index_name = 'uk_conversation_session_conversation_id'
);
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND column_name = 'conversation_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'ALTER TABLE conversation_session ADD CONSTRAINT uk_conversation_session_conversation_id UNIQUE (conversation_id)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND column_name = 'session_id'
);
SET @stmt := IF(@col_exists > 0, 'ALTER TABLE conversation_message CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND index_name = 'idx_conversation_message_session_no'
);
SET @stmt := IF(@idx_exists > 0, 'DROP INDEX idx_conversation_message_session_no ON conversation_message', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND index_name = 'idx_conversation_message_conversation_no'
);
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND column_name = 'conversation_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_conversation_message_conversation_no ON conversation_message (conversation_id, message_no)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @fk_exists := (
    SELECT COUNT(1) FROM information_schema.referential_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND constraint_name = 'fk_conversation_message_conversation_id'
);
SET @message_col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND column_name = 'conversation_id'
);
SET @session_col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND column_name = 'conversation_id'
);
SET @stmt := IF(
    @fk_exists = 0 AND @message_col_exists > 0 AND @session_col_exists > 0,
    'ALTER TABLE conversation_message ADD CONSTRAINT fk_conversation_message_conversation_id FOREIGN KEY (conversation_id) REFERENCES conversation_session (conversation_id) ON DELETE CASCADE',
    'DO 0'
);
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;
