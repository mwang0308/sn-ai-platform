-- system-server schema (MySQL)
-- Covers: kb_*, hotword_*, human_*

-- Copy of: system-server/src/main/resources/db/migration/V1__init.sql

CREATE TABLE IF NOT EXISTS kb_directory (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    doc_count INT NOT NULL DEFAULT 0,
    description VARCHAR(512),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS kb_document (
    id VARCHAR(64) PRIMARY KEY,
    directory_id VARCHAR(64),
    source_name VARCHAR(255),
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_document_directory_id ON kb_document (directory_id);

CREATE TABLE IF NOT EXISTS kb_document_segment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    document_id VARCHAR(64) NOT NULL,
    seg_no INT NOT NULL,
    content TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_document_segment_document_id ON kb_document_segment (document_id);

CREATE TABLE IF NOT EXISTS kb_chunk_rule (
    id VARCHAR(64) PRIMARY KEY,
    rule_type VARCHAR(32) NOT NULL,
    config_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS kb_chunk (
    id VARCHAR(64) PRIMARY KEY,
    document_id VARCHAR(64),
    directory_id VARCHAR(64),
    chunk_text TEXT,
    page_no INT,
    chunk_rule_type VARCHAR(32),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_chunk_document_id ON kb_chunk (document_id);
CREATE INDEX idx_kb_chunk_directory_id ON kb_chunk (directory_id);

CREATE TABLE IF NOT EXISTS kb_publish_version (
    id VARCHAR(64) PRIMARY KEY,
    document_id VARCHAR(64) NOT NULL,
    publish_version VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PROCESSING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_publish_version_document_id ON kb_publish_version (document_id);

CREATE TABLE IF NOT EXISTS kb_retrieval_strategy (
    strategy_code VARCHAR(64) PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    scope_label VARCHAR(128),
    scope_type VARCHAR(32) NOT NULL,
    scope_id VARCHAR(64),
    recall_top_k INT,
    candidate_top_k INT,
    rerank_top_n INT,
    similarity_threshold DOUBLE,
    enable_query_rewrite BOOLEAN,
    enable_multi_query BOOLEAN,
    enable_rerank BOOLEAN,
    enable_compress BOOLEAN,
    description VARCHAR(1024),
    tags_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_retrieval_strategy_scope ON kb_retrieval_strategy (scope_type, scope_id);

CREATE TABLE IF NOT EXISTS kb_publish_task (
    task_id VARCHAR(64) PRIMARY KEY,
    document_id VARCHAR(64) NOT NULL,
    directory_id VARCHAR(64),
    directory_name VARCHAR(255),
    publish_version VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'PROCESSING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_publish_task_document_id ON kb_publish_task (document_id);

CREATE TABLE IF NOT EXISTS hotword_record (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    record_date DATE NOT NULL,
    question TEXT,
    keyword VARCHAR(64) NOT NULL,
    knowledge_base_id VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_hotword_record_date ON hotword_record (record_date);
CREATE INDEX idx_hotword_record_keyword ON hotword_record (keyword);

CREATE TABLE IF NOT EXISTS hotword_daily_stat (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    stat_date DATE NOT NULL,
    keyword VARCHAR(64) NOT NULL,
    cnt INT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_hotword_daily_stat UNIQUE (stat_date, keyword)
);

CREATE INDEX idx_hotword_daily_stat_date ON hotword_daily_stat (stat_date);

CREATE TABLE IF NOT EXISTS human_ticket (
    ticket_id VARCHAR(64) PRIMARY KEY,
    session_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    question TEXT,
    status VARCHAR(32) NOT NULL,
    advisor_name VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    accepted_at TIMESTAMP NULL,
    closed_at TIMESTAMP NULL
);

CREATE INDEX idx_human_ticket_status ON human_ticket (status);
CREATE INDEX idx_human_ticket_session_id ON human_ticket (session_id);

CREATE TABLE IF NOT EXISTS human_ticket_event (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    ticket_id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    event_payload TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_human_ticket_event_ticket_id ON human_ticket_event (ticket_id);

CREATE TABLE IF NOT EXISTS human_advisor_status (
    advisor_name VARCHAR(64) PRIMARY KEY,
    status VARCHAR(32) NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

