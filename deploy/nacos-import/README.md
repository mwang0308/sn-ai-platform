# Nacos 配置导入包

该目录用于生成 Nacos 控制台可直接导入的配置 zip。

## 生成 zip

```powershell
cd F:\Idea\IdeaProject\sn-ai-platform\deploy\nacos-import
Compress-Archive -Path DEFAULT_GROUP -DestinationPath ..\nacos-import.zip -Force
```

## 导入方式

1. 打开 Nacos 控制台：`http://127.0.0.1:8848/nacos/`
2. 进入“配置管理 -> 配置列表”。
3. 点击“导入配置”。
4. 上传 `deploy/nacos-import.zip`。

## DataId

当前按默认 `DEFAULT_GROUP` 准备以下 DataId：

- `system-server.yaml`
- `chat-gateway-server.yaml`
- `ai-agent-service.yaml`
- `integration-adapter-service.yaml`
- `mcp-service.yaml`

这些配置用于覆盖各服务 `application.yml` 中的默认值。没有导入时，服务会使用本地默认配置。
