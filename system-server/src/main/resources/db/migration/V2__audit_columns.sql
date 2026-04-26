-- system-server: ensure standard audit columns exist for existing tables.
-- This script is idempotent (safe to run repeatedly).

-- kb_directory
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_directory' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_directory ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_directory' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_directory ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_directory' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_directory ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_document
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_document' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_document ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_document' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_document ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_document' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_document ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_document_segment
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_document_segment' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_document_segment ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_document_segment' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_document_segment ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_document_segment' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_document_segment ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_chunk_rule
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk_rule' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk_rule ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk_rule' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk_rule ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk_rule' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk_rule ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_chunk
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_publish_version
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_publish_version' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_publish_version ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_publish_version' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_publish_version ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_publish_version' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_publish_version ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_retrieval_strategy
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_retrieval_strategy' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_retrieval_strategy ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_retrieval_strategy' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_retrieval_strategy ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_retrieval_strategy' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_retrieval_strategy ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- kb_publish_task
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_publish_task' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_publish_task ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_publish_task' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_publish_task ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_publish_task' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_publish_task ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- hotword_record
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'hotword_record' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE hotword_record ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'hotword_record' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE hotword_record ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'hotword_record' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE hotword_record ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- hotword_daily_stat
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'hotword_daily_stat' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE hotword_daily_stat ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'hotword_daily_stat' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE hotword_daily_stat ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'hotword_daily_stat' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE hotword_daily_stat ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- human_ticket
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_ticket' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_ticket ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_ticket' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_ticket ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_ticket' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_ticket ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- human_ticket_event
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_ticket_event' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_ticket_event ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_ticket_event' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_ticket_event ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_ticket_event' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_ticket_event ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- human_advisor_status
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_advisor_status' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_advisor_status ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_advisor_status' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_advisor_status ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'human_advisor_status' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE human_advisor_status ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;
