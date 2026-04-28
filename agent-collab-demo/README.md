# agent-collab-demo

一个最小可运行的本地 Ollama 学习示例（LangChain4j ReAct + tools）。

## MCP 学习示例

这个模块里额外提供了几个“调用独立 MCP 服务”的 Spring AI 示例：

- 独立服务端模块：`mcp-service`
- 当前模块里的客户端示例：`org.sn.demo.toy.springai.SpringAiMcpClientToy`
- Ollama + MCP + Tool Calling 联调示例：`org.sn.demo.toy.springai.SpringAiMcpOllamaToolCallingToy`
- MCP 工具缺参后追问用户再继续调用示例：`org.sn.demo.toy.springai.SpringAiMcpInteractiveToolArgsToy`
- LangGraph4j 中断/恢复后继续 MCP Tool 调用示例：`org.sn.demo.toy.springai.LangGraph4jMcpInterruptResumeToy`

先启动独立 MCP 服务：

```bash
mvn -pl mcp-service -DskipTests spring-boot:run
```

### 1. 纯 MCP 直连调用

```bash
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.SpringAiMcpClientToy"
```

### 2. 工具缺参时先向用户追问

这个 demo 会读取 `expense_create` 的 schema，先故意只传一部分参数，
再根据 tool 的 `required` 字段在控制台提示你补齐缺失参数，最后才真正调用工具。

```bash
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.SpringAiMcpInteractiveToolArgsToy"
```

### 3. Ollama + MCP + Tool Calling

### 3. LangGraph4j interrupt / resume + MCP Tool

这个 demo 会在 graph 里先校验工具参数，如果缺少必填项，就在 `await_user_input`
节点前中断；外层应用拿到中断后的 state 后向用户追问，再通过 `updateState + resume`
继续执行，最后真正调用 `expense_create`。

```bash
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.LangGraph4jMcpInterruptResumeToy"
```

### 4. Ollama + MCP + Tool Calling

如果你要看“大模型 + MCP + tools”的完整链路，先确认本机 Ollama 已启动并且模型已准备好，
再运行：

```bash
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.SpringAiMcpOllamaToolCallingToy"
```

相关配置文件：

- `src/main/resources/mcp-ollama.properties`
