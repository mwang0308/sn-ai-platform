# Nacos 配置导入包

这个目录用于生成一个可在 Nacos 控制台“配置管理 -> 配置列表 -> 导入配置”直接上传的 zip 包。

## 生成 zip

```powershell
cd F:\Idea\IdeaProject\sn-ai-platform\deploy\nacos-import
Compress-Archive -Path DEFAULT_GROUP -DestinationPath ..\\nacos-import.zip -Force
```

## DataId

当前按默认 `DEFAULT_GROUP`，准备了以下 DataId（后缀 `.yaml`）：

- `ai-agent-service.yaml`
- `chat-gateway-server.yaml`
- `system-server.yaml`
- `integration-adapter-service.yaml`
- `mcp-service.yaml`

