-- ai-agent-service: persist LangGraph checkpoints in MySQL.

CREATE TABLE IF NOT EXISTS langgraph_checkpoint (
    thread_id VARCHAR(128) PRIMARY KEY COMMENT 'LangGraph threadId，报账流程使用 caseId',
    checkpoint_json LONGTEXT NOT NULL COMMENT '当前 checkpoint 列表 JSON',
    released_json LONGTEXT NULL COMMENT '流程结束时释放的 checkpoint 快照',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='LangGraph checkpoint 持久化';
