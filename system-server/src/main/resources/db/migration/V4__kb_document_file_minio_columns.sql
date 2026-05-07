ALTER TABLE kb_document_file
    ADD COLUMN IF NOT EXISTS storage_bucket VARCHAR(128) NULL COMMENT '对象存储桶' AFTER sha256,
    ADD COLUMN IF NOT EXISTS storage_object_key VARCHAR(512) NULL COMMENT '对象存储对象Key' AFTER storage_bucket;
