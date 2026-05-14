-- ai-agent-service: 通用会话消息中心（先给 KB_QA 使用，聊天室后续复用）。

CREATE TABLE IF NOT EXISTS conversation_session (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    session_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    scene_type VARCHAR(32) NOT NULL COMMENT '场景类型',
    user_id VARCHAR(64) COMMENT '用户ID',
    knowledge_base_id VARCHAR(64) COMMENT '知识库ID',
    title VARCHAR(255) COMMENT '会话标题',
    status VARCHAR(32) COMMENT '会话状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT uk_conversation_session_session_id UNIQUE (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通用会话';

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_session'
      AND index_name = 'idx_conversation_session_scene_type'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_conversation_session_scene_type ON conversation_session (scene_type, updated_at)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_session'
      AND index_name = 'idx_conversation_session_kb_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_conversation_session_kb_id ON conversation_session (knowledge_base_id, updated_at)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS conversation_message (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    session_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    message_no INT NOT NULL COMMENT '消息序号',
    role VARCHAR(32) NOT NULL COMMENT '消息角色',
    message_type VARCHAR(32) NOT NULL COMMENT '消息类型',
    content_format VARCHAR(32) NOT NULL COMMENT '内容格式',
    content LONGTEXT COMMENT '消息正文',
    trace_json LONGTEXT COMMENT '溯源(JSON)',
    meta_json LONGTEXT COMMENT '扩展元数据(JSON)',
    status VARCHAR(32) COMMENT '消息状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_conversation_message_session_id FOREIGN KEY (session_id) REFERENCES conversation_session (session_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通用消息';

SET @idx_exists := (
    SELECT COUNT(1) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND index_name = 'idx_conversation_message_session_no'
);
SET @col_exists := (
    SELECT COUNT(1) FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND column_name = 'session_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_conversation_message_session_no ON conversation_message (session_id, message_no)', 'DO 0');
PREPARE s FROM @stmt; EXECUTE s; DEALLOCATE PREPARE s;
