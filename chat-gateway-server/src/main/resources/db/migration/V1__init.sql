-- chat-gateway-server schema (MySQL 8.4)

CREATE TABLE IF NOT EXISTS conversation_session (
    session_id VARCHAR(64) PRIMARY KEY COMMENT '会话ID',
    user_id VARCHAR(64) COMMENT '用户ID',
    knowledge_base_id VARCHAR(64) COMMENT '知识库ID',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT '会话状态',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_session'
      AND index_name = 'idx_conversation_session_user_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_conversation_session_user_id ON conversation_session (user_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_session'
      AND index_name = 'idx_conversation_session_updated_at'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_conversation_session_updated_at ON conversation_session (updated_at)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS conversation_message (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    session_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    role VARCHAR(32) NOT NULL COMMENT '消息角色(USER/ASSISTANT/SYSTEM等)',
    sender VARCHAR(64) COMMENT '发送方标识',
    content TEXT NOT NULL COMMENT '消息内容',
    intent VARCHAR(32) COMMENT '意图类型',
    ticket_id VARCHAR(64) COMMENT '关联工单ID',
    confidence DOUBLE COMMENT '置信度',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_conversation_message_session_id FOREIGN KEY (session_id) REFERENCES conversation_session (session_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话消息';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND index_name = 'idx_conversation_message_session_id'
);
SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND column_name = 'session_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_conversation_message_session_id ON conversation_message (session_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_message'
      AND index_name = 'idx_conversation_message_created_at'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_conversation_message_created_at ON conversation_message (created_at)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS conversation_attachment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    message_id BIGINT NOT NULL COMMENT '消息ID',
    attachment_type VARCHAR(32) NOT NULL COMMENT '附件类型',
    url VARCHAR(1024) COMMENT '附件URL',
    meta_json TEXT COMMENT '附件元数据(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_conversation_attachment_message_id FOREIGN KEY (message_id) REFERENCES conversation_message (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='消息附件';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_attachment'
      AND index_name = 'idx_conversation_attachment_message_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_conversation_attachment_message_id ON conversation_attachment (message_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS conversation_trace (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    session_id VARCHAR(64) NOT NULL COMMENT '会话ID',
    trace_id VARCHAR(64) COMMENT '链路追踪ID',
    event_type VARCHAR(64) NOT NULL COMMENT '事件类型',
    payload_json TEXT COMMENT '事件载荷(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='会话追踪事件';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND index_name = 'idx_conversation_trace_session_id'
);
SET @col_exists := (
    SELECT COUNT(1)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'conversation_trace'
      AND column_name = 'session_id'
);
SET @stmt := IF(@idx_exists = 0 AND @col_exists > 0, 'CREATE INDEX idx_conversation_trace_session_id ON conversation_trace (session_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
