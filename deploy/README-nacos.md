# Nacos 本地说明

Nacos 在本项目中是可选的配置中心/注册中心。各服务的 `application.yml` 都使用了 `optional:nacos:...`，因此本地不启动 Nacos 时服务也可以使用默认配置启动。

## 启动 Nacos

```powershell
cd F:\Idea\IdeaProject\sn-ai-platform
docker compose -f deploy/docker-compose.nacos.yml up -d
```

控制台：

```text
http://127.0.0.1:8848/nacos/
```

## DataId 约定

默认 Group：`DEFAULT_GROUP`

DataId：

- `system-server.yaml`
- `chat-gateway-server.yaml`
- `ai-agent-service.yaml`
- `integration-adapter-service.yaml`
- `mcp-service.yaml`

## 当前配置差异

- `system-server`、`chat-gateway-server`、`ai-agent-service`、`integration-adapter-service` 默认启用 Nacos discovery/config 客户端。
- `mcp-service` 默认关闭 Nacos discovery/config，可通过环境变量开启：
  - `NACOS_DISCOVERY_ENABLED=true`
  - `NACOS_DISCOVERY_REGISTER_ENABLED=true`
  - `NACOS_CONFIG_ENABLED=true`

## 导入配置

可使用 `deploy/nacos-import` 下的模板生成 zip 后在 Nacos 控制台导入。详见 `deploy/nacos-import/README.md`。
