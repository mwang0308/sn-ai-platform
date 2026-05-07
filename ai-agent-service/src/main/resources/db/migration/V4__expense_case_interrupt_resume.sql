-- ai-agent-service: add interrupt/resume slots for expense flow.

SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_case'
      AND column_name = 'cost_center'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE expense_case ADD COLUMN cost_center VARCHAR(128) NULL COMMENT ''成本中心''',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_case'
      AND column_name = 'image_info'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE expense_case ADD COLUMN image_info VARCHAR(4000) NULL COMMENT ''影像信息/OCR/附件摘要''',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_case'
      AND column_name = 'expense_content'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE expense_case ADD COLUMN expense_content VARCHAR(2000) NULL COMMENT ''报账内容''',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
