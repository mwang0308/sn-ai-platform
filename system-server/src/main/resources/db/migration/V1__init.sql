-- system-server schema (MySQL 8.4)

CREATE TABLE IF NOT EXISTS kb_directory (
    id VARCHAR(64) PRIMARY KEY COMMENT '目录ID',
    name VARCHAR(128) NOT NULL COMMENT '目录名称',
    doc_count INT NOT NULL DEFAULT 0 COMMENT '文档数量',
    description VARCHAR(512) COMMENT '目录描述',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库目录';

CREATE TABLE IF NOT EXISTS kb_document (
    id VARCHAR(64) PRIMARY KEY COMMENT '文档ID',
    directory_id VARCHAR(64) COMMENT '目录ID',
    source_name VARCHAR(255) COMMENT '源文件名/来源标识',
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT' COMMENT '状态(DRAFT/PROCESSING/PUBLISHED等)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库文档';

CREATE TABLE IF NOT EXISTS kb_document_file (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    document_id VARCHAR(64) NOT NULL COMMENT '文档ID',
    file_name VARCHAR(255) NOT NULL COMMENT '原始文件名',
    content_type VARCHAR(128) COMMENT 'Content-Type',
    file_size BIGINT NOT NULL DEFAULT 0 COMMENT '文件大小(bytes)',
    sha256 VARCHAR(64) COMMENT '内容摘要(SHA256)',
    storage_bucket VARCHAR(128) COMMENT '对象存储桶',
    storage_object_key VARCHAR(512) COMMENT '对象存储对象Key',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档原文件';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_document_file'
      AND index_name = 'idx_kb_document_file_document_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_document_file_document_id ON kb_document_file (document_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_document'
      AND index_name = 'idx_kb_document_directory_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_document_directory_id ON kb_document (directory_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS kb_document_segment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    document_id VARCHAR(64) NOT NULL COMMENT '文档ID',
    seg_no INT NOT NULL COMMENT '分段序号',
    content TEXT COMMENT '分段内容',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档分段';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_document_segment'
      AND index_name = 'idx_kb_document_segment_document_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_document_segment_document_id ON kb_document_segment (document_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS kb_chunk_rule (
    id VARCHAR(64) PRIMARY KEY COMMENT '规则ID',
    rule_type VARCHAR(32) NOT NULL COMMENT '规则类型',
    config_json TEXT COMMENT '规则配置(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='切块规则';

CREATE TABLE IF NOT EXISTS kb_chunk (
    id VARCHAR(64) PRIMARY KEY COMMENT 'Chunk ID',
    document_id VARCHAR(64) COMMENT '文档ID',
    directory_id VARCHAR(64) COMMENT '目录ID',
    chunk_text TEXT COMMENT 'Chunk 文本',
    page_no INT COMMENT '页码(可选)',
    chunk_rule_type VARCHAR(32) COMMENT '切块规则类型',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识块(Chunk)';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_chunk'
      AND index_name = 'idx_kb_chunk_document_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_chunk_document_id ON kb_chunk (document_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_chunk'
      AND index_name = 'idx_kb_chunk_directory_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_chunk_directory_id ON kb_chunk (directory_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS kb_publish_version (
    id VARCHAR(64) PRIMARY KEY COMMENT '发布记录ID',
    document_id VARCHAR(64) NOT NULL COMMENT '文档ID',
    publish_version VARCHAR(64) NOT NULL COMMENT '发布版本号',
    status VARCHAR(32) NOT NULL DEFAULT 'PROCESSING' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='发布版本记录';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_publish_version'
      AND index_name = 'idx_kb_publish_version_document_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_publish_version_document_id ON kb_publish_version (document_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS kb_retrieval_strategy (
    strategy_code VARCHAR(64) PRIMARY KEY COMMENT '策略编码',
    name VARCHAR(128) NOT NULL COMMENT '策略名称',
    scope_label VARCHAR(128) COMMENT '作用域标签(展示用)',
    scope_type VARCHAR(32) NOT NULL COMMENT '作用域类型',
    scope_id VARCHAR(64) COMMENT '作用域ID',
    recall_top_k INT COMMENT '召回TopK',
    candidate_top_k INT COMMENT '候选TopK',
    rerank_top_n INT COMMENT '重排TopN',
    similarity_threshold DOUBLE COMMENT '相似度阈值',
    enable_query_rewrite BOOLEAN COMMENT '是否启用查询改写',
    enable_multi_query BOOLEAN COMMENT '是否启用多查询',
    enable_rerank BOOLEAN COMMENT '是否启用重排',
    enable_compress BOOLEAN COMMENT '是否启用压缩',
    description VARCHAR(1024) COMMENT '描述',
    tags_json TEXT COMMENT '标签(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='检索策略';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_retrieval_strategy'
      AND index_name = 'idx_kb_retrieval_strategy_scope'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_retrieval_strategy_scope ON kb_retrieval_strategy (scope_type, scope_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS kb_publish_task (
    task_id VARCHAR(64) PRIMARY KEY COMMENT '任务ID',
    document_id VARCHAR(64) NOT NULL COMMENT '文档ID',
    directory_id VARCHAR(64) COMMENT '目录ID',
    directory_name VARCHAR(255) COMMENT '目录名称(冗余)',
    publish_version VARCHAR(64) COMMENT '发布版本号',
    status VARCHAR(32) NOT NULL DEFAULT 'PROCESSING' COMMENT '状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='发布任务';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'kb_publish_task'
      AND index_name = 'idx_kb_publish_task_document_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_kb_publish_task_document_id ON kb_publish_task (document_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS hotword_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    record_date DATE NOT NULL COMMENT '记录日期',
    question TEXT COMMENT '原始问题',
    keyword VARCHAR(64) NOT NULL COMMENT '关键词',
    knowledge_base_id VARCHAR(64) COMMENT '知识库ID',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='热词记录';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'hotword_record'
      AND index_name = 'idx_hotword_record_date'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_hotword_record_date ON hotword_record (record_date)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'hotword_record'
      AND index_name = 'idx_hotword_record_keyword'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_hotword_record_keyword ON hotword_record (keyword)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS hotword_daily_stat (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    stat_date DATE NOT NULL COMMENT '统计日期',
    keyword VARCHAR(64) NOT NULL COMMENT '关键词',
    cnt INT NOT NULL COMMENT '出现次数',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT uk_hotword_daily_stat UNIQUE (stat_date, keyword)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='热词日统计';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'hotword_daily_stat'
      AND index_name = 'idx_hotword_daily_stat_date'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_hotword_daily_stat_date ON hotword_daily_stat (stat_date)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS human_ticket (
    ticket_id VARCHAR(64) PRIMARY KEY COMMENT '工单ID',
    session_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    user_id VARCHAR(64) NOT NULL COMMENT '用户ID',
    question TEXT COMMENT '用户问题',
    status VARCHAR(32) NOT NULL COMMENT '工单状态',
    advisor_name VARCHAR(64) COMMENT '顾问/客服名称',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    accepted_at TIMESTAMP NULL DEFAULT NULL COMMENT '接单时间',
    closed_at TIMESTAMP NULL DEFAULT NULL COMMENT '关闭时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='人工工单';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND index_name = 'idx_human_ticket_status'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_human_ticket_status ON human_ticket (status)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND index_name = 'idx_human_ticket_session_id'
);
SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket'
      AND column_name = 'session_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_human_ticket_session_id ON human_ticket (session_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS human_ticket_event (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    ticket_id VARCHAR(64) NOT NULL COMMENT '工单ID',
    event_type VARCHAR(64) NOT NULL COMMENT '事件类型',
    event_payload TEXT COMMENT '事件载荷',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工单事件';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'human_ticket_event'
      AND index_name = 'idx_human_ticket_event_ticket_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_human_ticket_event_ticket_id ON human_ticket_event (ticket_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS human_advisor_status (
    advisor_name VARCHAR(64) PRIMARY KEY COMMENT '顾问名称',
    status VARCHAR(32) NOT NULL COMMENT '状态(ONLINE/OFFLINE等)',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='顾问状态';
