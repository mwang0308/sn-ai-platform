SET @fk_exists := (
    SELECT COUNT(1)
    FROM information_schema.referential_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND constraint_name = 'fk_conversation_message_session_id'
);
SET @stmt := IF(@fk_exists > 0, 'ALTER TABLE conversation_message DROP FOREIGN KEY fk_conversation_message_session_id', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @session_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_session'
      AND column_name = 'session_id'
);
SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_session'
      AND column_name = 'conversation_id'
);
SET @stmt := IF(@session_col_exists > 0 AND @conversation_col_exists = 0,
    'ALTER TABLE conversation_session CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID''',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @session_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND column_name = 'session_id'
);
SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND column_name = 'conversation_id'
);
SET @stmt := IF(@session_col_exists > 0 AND @conversation_col_exists = 0,
    'ALTER TABLE conversation_message CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID''',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @session_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND column_name = 'session_id'
);
SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND column_name = 'conversation_id'
);
SET @stmt := IF(@session_col_exists > 0 AND @conversation_col_exists = 0,
    'ALTER TABLE conversation_trace CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID''',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND index_name = 'idx_conversation_message_session_id'
);
SET @stmt := IF(@idx_exists > 0, 'DROP INDEX idx_conversation_message_session_id ON conversation_message', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND column_name = 'conversation_id'
);
SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND index_name = 'idx_conversation_message_conversation_id'
);
SET @stmt := IF(@conversation_col_exists > 0 AND @idx_exists = 0,
    'CREATE INDEX idx_conversation_message_conversation_id ON conversation_message (conversation_id)',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND index_name = 'idx_conversation_trace_session_id'
);
SET @stmt := IF(@idx_exists > 0, 'DROP INDEX idx_conversation_trace_session_id ON conversation_trace', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND column_name = 'conversation_id'
);
SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND index_name = 'idx_conversation_trace_conversation_id'
);
SET @stmt := IF(@conversation_col_exists > 0 AND @idx_exists = 0,
    'CREATE INDEX idx_conversation_trace_conversation_id ON conversation_trace (conversation_id)',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @fk_exists := (
    SELECT COUNT(1)
    FROM information_schema.referential_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND constraint_name = 'fk_conversation_message_conversation_id'
);
SET @stmt := IF(@fk_exists = 0,
    'ALTER TABLE conversation_message ADD CONSTRAINT fk_conversation_message_conversation_id FOREIGN KEY (conversation_id) REFERENCES conversation_session (conversation_id) ON DELETE CASCADE',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
