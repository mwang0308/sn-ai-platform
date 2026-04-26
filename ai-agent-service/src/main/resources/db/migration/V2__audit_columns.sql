-- ai-agent-service: ensure standard audit columns exist for existing tables.
-- This script is idempotent (safe to run repeatedly).

-- agent_run
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_run ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_run ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_run' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_run ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- agent_step_log
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_step_log' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_step_log ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_step_log' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_step_log ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_step_log' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_step_log ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- agent_tool_call_log
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_tool_call_log' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_tool_call_log ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_tool_call_log' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_tool_call_log ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_tool_call_log' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_tool_call_log ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- agent_memory_snapshot
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_memory_snapshot' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_memory_snapshot ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_memory_snapshot' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_memory_snapshot ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'agent_memory_snapshot' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE agent_memory_snapshot ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- expense_case
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- expense_case_step
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case_step' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case_step ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case_step' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case_step ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case_step' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case_step ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- expense_invoice_asset
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_invoice_asset' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_invoice_asset ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_invoice_asset' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_invoice_asset ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_invoice_asset' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_invoice_asset ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

-- expense_external_result
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_external_result' AND column_name = 'created_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_external_result ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT ''创建时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_external_result' AND column_name = 'updated_at'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_external_result ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT ''更新时间''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_external_result' AND column_name = 'is_deleted'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_external_result ADD COLUMN is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''删除标记(0=未删,1=已删)''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

