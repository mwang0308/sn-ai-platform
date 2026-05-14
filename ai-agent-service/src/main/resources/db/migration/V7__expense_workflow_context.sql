-- ai-agent-service: extend expense case for intelligent reimbursement workflow.

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'expense_type'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN expense_type VARCHAR(64) NULL COMMENT ''报账类型编码''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'expense_type_name'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN expense_type_name VARCHAR(128) NULL COMMENT ''报账类型名称''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'company_code'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN company_code VARCHAR(64) NULL COMMENT ''公司代码''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'company_name'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN company_name VARCHAR(128) NULL COMMENT ''公司名称''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'cost_center_name'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN cost_center_name VARCHAR(128) NULL COMMENT ''成本中心名称''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'profit_center'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN profit_center VARCHAR(128) NULL COMMENT ''利润中心''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'profit_center_name'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN profit_center_name VARCHAR(128) NULL COMMENT ''利润中心名称''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'selected_image_id'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN selected_image_id VARCHAR(128) NULL COMMENT ''选中影像ID''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'application_id'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN application_id VARCHAR(128) NULL COMMENT ''选中申请单ID''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'amount_confirmed'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN amount_confirmed TINYINT(1) NULL COMMENT ''金额是否确认''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'current_step'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN current_step VARCHAR(64) NULL COMMENT ''当前工作流步骤''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'expense_case' AND column_name = 'workflow_payload_json'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE expense_case ADD COLUMN workflow_payload_json TEXT NULL COMMENT ''工作流交互载荷''', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;
