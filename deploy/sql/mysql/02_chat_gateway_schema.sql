-- chat-gateway-server schema (MySQL)
-- Covers: conversation_session, conversation_message

-- Copy of: chat-gateway-server/src/main/resources/db/migration/V1__init.sql

CREATE TABLE IF NOT EXISTS conversation_session (
    session_id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64),
    knowledge_base_id VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_conversation_session_user_id ON conversation_session (user_id);
CREATE INDEX idx_conversation_session_updated_at ON conversation_session (updated_at);

CREATE TABLE IF NOT EXISTS conversation_message (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id VARCHAR(64) NOT NULL,
    role VARCHAR(32) NOT NULL,
    sender VARCHAR(64),
    content TEXT NOT NULL,
    intent VARCHAR(32),
    ticket_id VARCHAR(64),
    confidence DOUBLE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_conversation_message_session_id FOREIGN KEY (session_id) REFERENCES conversation_session (session_id) ON DELETE CASCADE
);

CREATE INDEX idx_conversation_message_session_id ON conversation_message (session_id);
CREATE INDEX idx_conversation_message_created_at ON conversation_message (created_at);

CREATE TABLE IF NOT EXISTS conversation_attachment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    message_id BIGINT NOT NULL,
    attachment_type VARCHAR(32) NOT NULL,
    url VARCHAR(1024),
    meta_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_conversation_attachment_message_id FOREIGN KEY (message_id) REFERENCES conversation_message (id) ON DELETE CASCADE
);

CREATE INDEX idx_conversation_attachment_message_id ON conversation_attachment (message_id);

CREATE TABLE IF NOT EXISTS conversation_trace (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id VARCHAR(64) NOT NULL,
    trace_id VARCHAR(64),
    event_type VARCHAR(64) NOT NULL,
    payload_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_conversation_trace_session_id ON conversation_trace (session_id);
