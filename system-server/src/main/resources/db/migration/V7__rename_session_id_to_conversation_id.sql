SET @session_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND column_name = 'session_id'
);
SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND column_name = 'conversation_id'
);
SET @stmt := IF(@session_col_exists > 0 AND @conversation_col_exists = 0,
    'ALTER TABLE human_ticket CHANGE COLUMN session_id conversation_id VARCHAR(64) NOT NULL COMMENT ''会话ID''',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND index_name = 'idx_human_ticket_session_id'
);
SET @stmt := IF(@idx_exists > 0, 'DROP INDEX idx_human_ticket_session_id ON human_ticket', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @conversation_col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND column_name = 'conversation_id'
);
SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND index_name = 'idx_human_ticket_conversation_id'
);
SET @stmt := IF(@conversation_col_exists > 0 AND @idx_exists = 0,
    'CREATE INDEX idx_human_ticket_conversation_id ON human_ticket (conversation_id)',
    'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
