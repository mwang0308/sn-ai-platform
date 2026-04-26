-- chat-gateway-server: ensure standard audit columns exist for existing tables.
-- This script is idempotent (safe to run repeatedly).

-- conversation_session
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_session ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_session ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_session' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_session ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- conversation_message
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_message ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_message ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_message' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_message ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- conversation_attachment
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_attachment' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_attachment ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_attachment' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_attachment ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_attachment' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_attachment ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- conversation_trace
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_trace' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_trace ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_trace' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_trace ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'conversation_trace' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE conversation_trace ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

