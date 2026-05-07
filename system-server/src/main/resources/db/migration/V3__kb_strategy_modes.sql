SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_retrieval_strategy' AND column_name = 'retrieval_mode'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_retrieval_strategy ADD COLUMN retrieval_mode VARCHAR(64) NULL COMMENT ''检索模式'' AFTER name', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_retrieval_strategy' AND column_name = 'file_retrieval_mode'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_retrieval_strategy ADD COLUMN file_retrieval_mode VARCHAR(64) NULL COMMENT ''文件管理检索模式'' AFTER retrieval_mode', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
