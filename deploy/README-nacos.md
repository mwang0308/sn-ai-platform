# Nacos (本地) 启动与 DataId 约定

## 启动

```powershell
cd F:\Idea\IdeaProject\sn-ai-platform
docker compose -f deploy/docker-compose.nacos.yml up -d
```

默认控制台：`http://127.0.0.1:8848/nacos/`

## 服务端配置与 DataId

本项目已在各服务的 `application.yml` 里配置：

- `NACOS_SERVER_ADDR` 默认 `127.0.0.1:8848`
- `spring.config.import=optional:nacos:${spring.application.name}.${spring.cloud.nacos.config.file-extension}`，并设置 `spring.cloud.nacos.config.file-extension=yaml`

因此在 Nacos 配置中心里，按默认 `DEFAULT_GROUP` 创建以下 DataId（后缀为 `.yaml`）即可覆盖/集中管理配置：

- `ai-agent-service.yaml`
- `chat-gateway-server.yaml`
- `system-server.yaml`
- `integration-adapter-service.yaml`
- `mcp-service.yaml`
