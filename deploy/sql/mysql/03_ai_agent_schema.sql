-- ai-agent-service schema (MySQL 8.4)
USE sn_platform_agent;

CREATE TABLE IF NOT EXISTS agent_run (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    run_id VARCHAR(64) NOT NULL COMMENT '运行ID',
    session_id VARCHAR(64) COMMENT '会话ID',
    user_id VARCHAR(64) COMMENT '用户ID',
    knowledge_base_id VARCHAR(64) COMMENT '知识库ID',
    trace_id VARCHAR(64) COMMENT '链路追踪ID',
    input_type VARCHAR(32) COMMENT '输入类型',
    input_content TEXT COMMENT '输入内容',
    intent VARCHAR(32) COMMENT '意图',
    next_action VARCHAR(64) COMMENT '下一步动作',
    confidence DOUBLE COMMENT '置信度',
    need_human BOOLEAN COMMENT '是否需要人工',
    message TEXT COMMENT '对外返回消息',
    follow_up_suggestion TEXT COMMENT '追问建议',
    required_slots_json TEXT COMMENT '必填槽位(JSON)',
    request_json TEXT COMMENT '请求(JSON)',
    response_json TEXT COMMENT '响应(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT uk_agent_run_run_id UNIQUE (run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体运行记录';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'agent_run'
      AND index_name = 'idx_agent_run_session_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_agent_run_session_id ON agent_run (session_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'agent_run'
      AND index_name = 'idx_agent_run_created_at'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_agent_run_created_at ON agent_run (created_at)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS agent_step_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    run_id VARCHAR(64) NOT NULL COMMENT '运行ID',
    step_no INT NOT NULL COMMENT '步骤序号',
    stage VARCHAR(32) NOT NULL COMMENT '阶段/模块',
    message VARCHAR(255) NOT NULL COMMENT '步骤描述',
    at_time TIMESTAMP NOT NULL COMMENT '发生时间',
    meta_json TEXT COMMENT '元数据(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_agent_step_log_run_id FOREIGN KEY (run_id) REFERENCES agent_run (run_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='智能体步骤日志';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'agent_step_log'
      AND index_name = 'idx_agent_step_log_run_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_agent_step_log_run_id ON agent_step_log (run_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS agent_tool_call_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    run_id VARCHAR(64) NOT NULL COMMENT '运行ID',
    step_no INT COMMENT '步骤序号(可选)',
    tool_name VARCHAR(64) NOT NULL COMMENT '工具名称',
    request_json TEXT COMMENT '工具入参(JSON)',
    response_json TEXT COMMENT '工具输出(JSON)',
    success BOOLEAN COMMENT '是否成功',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='工具调用日志';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'agent_tool_call_log'
      AND index_name = 'idx_agent_tool_call_log_run_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_agent_tool_call_log_run_id ON agent_tool_call_log (run_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS agent_memory_snapshot (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    run_id VARCHAR(64) NOT NULL COMMENT '运行ID',
    snapshot_json TEXT COMMENT '快照(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='记忆快照';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'agent_memory_snapshot'
      AND index_name = 'idx_agent_memory_snapshot_run_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_agent_memory_snapshot_run_id ON agent_memory_snapshot (run_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS expense_case (
    case_id VARCHAR(64) PRIMARY KEY COMMENT '报销案例ID',
    session_id VARCHAR(64) COMMENT '会话ID',
    user_id VARCHAR(64) COMMENT '用户ID',
    status VARCHAR(32) NOT NULL COMMENT '状态',
    claimed_amount DECIMAL(12,2) NULL COMMENT '用户申报金额',
    cost_center VARCHAR(128) NULL COMMENT '成本中心',
    image_info VARCHAR(4000) NULL COMMENT '影像信息/OCR/附件摘要',
    expense_content VARCHAR(2000) NULL COMMENT '报账内容',
    invoice_provided TINYINT(1) NULL COMMENT '是否已提供发票线索',
    last_user_content VARCHAR(2000) NULL COMMENT '最近一次用户输入',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报销案例';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_case'
      AND index_name = 'idx_expense_case_session_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_expense_case_session_id ON expense_case (session_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS expense_case_step (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    case_id VARCHAR(64) NOT NULL COMMENT '报销案例ID',
    step_no INT NOT NULL COMMENT '步骤序号',
    step_name VARCHAR(64) NOT NULL COMMENT '步骤名称',
    status VARCHAR(32) NOT NULL COMMENT '状态',
    payload_json TEXT COMMENT '步骤载荷(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_expense_case_step_case_id FOREIGN KEY (case_id) REFERENCES expense_case (case_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报销步骤';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_case_step'
      AND index_name = 'idx_expense_case_step_case_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_expense_case_step_case_id ON expense_case_step (case_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS expense_invoice_asset (
    asset_id VARCHAR(64) PRIMARY KEY COMMENT '资产ID',
    case_id VARCHAR(64) NOT NULL COMMENT '报销案例ID',
    file_name VARCHAR(255) COMMENT '文件名',
    file_url VARCHAR(1024) COMMENT '文件URL',
    parse_result_json TEXT COMMENT '解析结果(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_expense_invoice_asset_case_id FOREIGN KEY (case_id) REFERENCES expense_case (case_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='发票附件';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_invoice_asset'
      AND index_name = 'idx_expense_invoice_asset_case_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_expense_invoice_asset_case_id ON expense_invoice_asset (case_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;

CREATE TABLE IF NOT EXISTS expense_external_result (
    id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '自增ID',
    case_id VARCHAR(64) NOT NULL COMMENT '报销案例ID',
    external_system VARCHAR(64) NOT NULL COMMENT '外部系统标识',
    external_id VARCHAR(128) COMMENT '外部系统单据ID',
    result_json TEXT COMMENT '外部结果(JSON)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '删除标记(0=未删,1=已删)',
    CONSTRAINT fk_expense_external_result_case_id FOREIGN KEY (case_id) REFERENCES expense_case (case_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部系统结果';

SET @idx_exists := (
    SELECT COUNT(1)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'expense_external_result'
      AND index_name = 'idx_expense_external_result_case_id'
);
SET @stmt := IF(@idx_exists = 0, 'CREATE INDEX idx_expense_external_result_case_id ON expense_external_result (case_id)', 'DO 0');
PREPARE s FROM @stmt;
EXECUTE s;
DEALLOCATE PREPARE s;
