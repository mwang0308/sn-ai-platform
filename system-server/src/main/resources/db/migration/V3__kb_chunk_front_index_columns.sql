-- kb_chunk front-index fields for advanced RAG.
-- Safe to run repeatedly.

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk' AND column_name = 'chunk_role'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk ADD COLUMN chunk_role VARCHAR(32) NULL COMMENT ''源块角色: source/parent/child'' AFTER chunk_rule_type', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk' AND column_name = 'parent_chunk_id'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk ADD COLUMN parent_chunk_id VARCHAR(64) NULL COMMENT ''父块ID'' AFTER chunk_role', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'kb_chunk' AND column_name = 'chunk_order'
);
SET @stmt := IF(@col_exists = 0, 'ALTER TABLE kb_chunk ADD COLUMN chunk_order INT NULL COMMENT ''块顺序'' AFTER parent_chunk_id', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;
