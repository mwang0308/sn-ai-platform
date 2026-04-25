# agent-collab-demo (toy)

一个最小可运行的本地 Ollama 学习示例（LangChain4j ReAct + tools）。

- 入口：`org.sn.demo.toy.LangChain4jReactToy`
- 配置：`src/main/resources/toy.properties`

## 运行

确保本机 Ollama 已启动，并已拉取模型（例如 `ollama pull llama3.1`），然后执行：

```powershell
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.LangChain4jReactToy"
```

## MCP 学习示例

这个模块里额外提供了一个“调用独立 MCP 服务”的 Spring AI 示例：

- 独立服务端模块：`mcp-service`
- 当前模块里的客户端示例：`org.sn.demo.toy.springai.SpringAiMcpClientToy`
- Ollama + MCP + Tool Calling 联调示例：`org.sn.demo.toy.springai.SpringAiMcpOllamaToolCallingToy`

先启动独立 MCP 服务：

```powershell
mvn -pl mcp-service -DskipTests spring-boot:run
```

再运行当前模块里的客户端 demo：

```powershell
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.SpringAiMcpClientToy"
```

如果你要看“大模型 + MCP + tools”的完整链路，先确认本机 Ollama 已启动并且模型已准备好，
然后运行：

```powershell
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.SpringAiMcpOllamaToolCallingToy"
```

配置文件：

- `src/main/resources/mcp-ollama.properties`
