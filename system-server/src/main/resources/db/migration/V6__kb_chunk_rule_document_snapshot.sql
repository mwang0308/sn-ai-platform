SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_chunk_rule'
      AND column_name = 'document_id'
);
SET @stmt := IF(
    @col_exists = 0,
    'ALTER TABLE kb_chunk_rule ADD COLUMN document_id VARCHAR(64) NULL COMMENT ''文档ID'' AFTER id',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

UPDATE kb_chunk_rule
SET document_id = id
WHERE document_id IS NULL OR document_id = '';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_chunk_rule'
      AND index_name = 'uk_kb_chunk_rule_document_id'
);
SET @stmt := IF(
    @idx_exists = 0,
    'CREATE UNIQUE INDEX uk_kb_chunk_rule_document_id ON kb_chunk_rule (document_id)',
    'DO 0'
);
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

ALTER TABLE kb_chunk_rule
    MODIFY COLUMN id VARCHAR(64) NOT NULL COMMENT '规则快照ID',
    MODIFY COLUMN document_id VARCHAR(64) NOT NULL COMMENT '文档ID';
