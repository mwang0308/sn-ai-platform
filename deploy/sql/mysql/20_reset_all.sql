-- DANGER: This will DROP databases and all data.
-- Use in mysql client (SOURCE supported).

DROP DATABASE IF EXISTS sn_platform_system;
DROP DATABASE IF EXISTS sn_platform_chat;
DROP DATABASE IF EXISTS sn_platform_agent;

SOURCE 00_create_databases.sql;
SOURCE 01_system_server_schema.sql;
SOURCE 02_chat_gateway_schema.sql;
SOURCE 03_ai_agent_schema.sql;
