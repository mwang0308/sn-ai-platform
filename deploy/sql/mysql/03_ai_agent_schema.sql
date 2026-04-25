-- ai-agent-service schema (MySQL)
-- Covers: agent_run, agent_step_log

-- Copy of: ai-agent-service/src/main/resources/db/migration/V1__init.sql

CREATE TABLE IF NOT EXISTS agent_run (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    run_id VARCHAR(64) NOT NULL,
    session_id VARCHAR(64),
    user_id VARCHAR(64),
    knowledge_base_id VARCHAR(64),
    trace_id VARCHAR(64),
    input_type VARCHAR(32),
    input_content TEXT,
    intent VARCHAR(32),
    next_action VARCHAR(64),
    confidence DOUBLE,
    need_human BOOLEAN,
    message TEXT,
    follow_up_suggestion TEXT,
    required_slots_json TEXT,
    request_json TEXT,
    response_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_agent_run_run_id UNIQUE (run_id)
);

CREATE INDEX idx_agent_run_session_id ON agent_run (session_id);
CREATE INDEX idx_agent_run_created_at ON agent_run (created_at);

CREATE TABLE IF NOT EXISTS agent_step_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    run_id VARCHAR(64) NOT NULL,
    step_no INT NOT NULL,
    stage VARCHAR(32) NOT NULL,
    message VARCHAR(255) NOT NULL,
    at_time TIMESTAMP NOT NULL,
    meta_json TEXT,
    CONSTRAINT fk_agent_step_log_run_id FOREIGN KEY (run_id) REFERENCES agent_run (run_id) ON DELETE CASCADE
);

CREATE INDEX idx_agent_step_log_run_id ON agent_step_log (run_id);

CREATE TABLE IF NOT EXISTS agent_tool_call_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    run_id VARCHAR(64) NOT NULL,
    step_no INT,
    tool_name VARCHAR(64) NOT NULL,
    request_json TEXT,
    response_json TEXT,
    success BOOLEAN,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_agent_tool_call_log_run_id ON agent_tool_call_log (run_id);

CREATE TABLE IF NOT EXISTS agent_memory_snapshot (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    run_id VARCHAR(64) NOT NULL,
    snapshot_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_agent_memory_snapshot_run_id ON agent_memory_snapshot (run_id);

CREATE TABLE IF NOT EXISTS expense_case (
    case_id VARCHAR(64) PRIMARY KEY,
    session_id VARCHAR(64),
    user_id VARCHAR(64),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_expense_case_session_id ON expense_case (session_id);

CREATE TABLE IF NOT EXISTS expense_case_step (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    case_id VARCHAR(64) NOT NULL,
    step_no INT NOT NULL,
    step_name VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    payload_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_expense_case_step_case_id FOREIGN KEY (case_id) REFERENCES expense_case (case_id) ON DELETE CASCADE
);

CREATE INDEX idx_expense_case_step_case_id ON expense_case_step (case_id);

CREATE TABLE IF NOT EXISTS expense_invoice_asset (
    asset_id VARCHAR(64) PRIMARY KEY,
    case_id VARCHAR(64) NOT NULL,
    file_name VARCHAR(255),
    file_url VARCHAR(1024),
    parse_result_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_expense_invoice_asset_case_id FOREIGN KEY (case_id) REFERENCES expense_case (case_id) ON DELETE CASCADE
);

CREATE INDEX idx_expense_invoice_asset_case_id ON expense_invoice_asset (case_id);

CREATE TABLE IF NOT EXISTS expense_external_result (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    case_id VARCHAR(64) NOT NULL,
    external_system VARCHAR(64) NOT NULL,
    external_id VARCHAR(128),
    result_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_expense_external_result_case_id FOREIGN KEY (case_id) REFERENCES expense_case (case_id) ON DELETE CASCADE
);

CREATE INDEX idx_expense_external_result_case_id ON expense_external_result (case_id);
