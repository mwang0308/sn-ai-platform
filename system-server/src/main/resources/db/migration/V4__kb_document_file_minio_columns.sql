SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_document_file'
      AND column_name = 'storage_bucket'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE kb_document_file ADD COLUMN storage_bucket VARCHAR(128) NULL COMMENT ''对象存储桶'' AFTER sha256',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_document_file'
      AND column_name = 'storage_object_key'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE kb_document_file ADD COLUMN storage_object_key VARCHAR(512) NULL COMMENT ''对象存储对象Key'' AFTER storage_bucket',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
