# SN AI Platform

## Modules

- `sn-platform-common`: shared contracts and base types
- `system-server`: knowledge base admin and human advisor backend
- `chat-gateway-server`: chat entry for HTTP, SSE and WebSocket
- `ai-agent-service`: routing, RAG and agent orchestration service
- `integration-adapter-service`: mock external system adapters

## Build

```bash
mvn clean verify
```

## Run

```bash
mvn -pl mcp-service spring-boot:run
mvn -pl system-server spring-boot:run
mvn -pl chat-gateway-server spring-boot:run
mvn -pl ai-agent-service spring-boot:run
mvn -pl integration-adapter-service spring-boot:run
```
