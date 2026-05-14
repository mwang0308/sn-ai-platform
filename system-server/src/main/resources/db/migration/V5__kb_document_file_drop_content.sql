SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_document_file'
      AND column_name = 'content'
);
SET @stmt := IF(
    @col_exists > 0,
    'ALTER TABLE kb_document_file DROP COLUMN content',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
