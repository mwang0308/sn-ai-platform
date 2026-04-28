-- ai-agent-service: persist expense flow slots across turns.

SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_case'
      AND column_name = 'claimed_amount'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE expense_case ADD COLUMN claimed_amount DECIMAL(12,2) NULL COMMENT ''用户申报金额'' AFTER status',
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
      AND column_name = 'invoice_provided'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE expense_case ADD COLUMN invoice_provided TINYINT(1) NULL COMMENT ''是否已提供发票线索'' AFTER claimed_amount',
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
      AND column_name = 'last_user_content'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE expense_case ADD COLUMN last_user_content VARCHAR(2000) NULL COMMENT ''最近一次用户输入'' AFTER invoice_provided',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
