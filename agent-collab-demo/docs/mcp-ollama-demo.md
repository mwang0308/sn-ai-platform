# MCP + Ollama Demo 说明

这份文档说明当前仓库里的一个最小联调示例：

- `mcp-service`：独立的 Spring AI MCP Server
- `agent-collab-demo`：Spring AI MCP Client + Ollama Tool Calling Demo

目标是把这条链路跑通：

`用户问题 -> Ollama -> 判断是否调工具 -> 通过 MCP 调远程工具 -> 工具结果回给模型 -> 最终回答`

## 相关代码

MCP 服务端：

- `mcp-service/src/main/java/org/sn/mcp/service/McpServiceApplication.java`
- `mcp-service/src/main/java/org/sn/mcp/service/tool/DemoMcpTools.java`
- `mcp-service/src/main/java/org/sn/mcp/service/config/McpToolConfiguration.java`

客户端 Demo：

- `agent-collab-demo/src/main/java/org/sn/demo/toy/springai/SpringAiMcpOllamaToolCallingToy.java`
- `agent-collab-demo/src/main/resources/mcp-ollama.properties`

## Demo 做了什么

`mcp-service` 提供 3 个远程工具：

- `echo(text)`：回显文本
- `add(a, b)`：返回两个整数之和
- `now()`：返回当前时间

`SpringAiMcpOllamaToolCallingToy` 做 4 件事：

1. 连接 `mcp-service`
2. 读取远程 MCP 工具
3. 把这些远程工具注册给 Ollama 做 tool calling
4. 让模型根据 prompt 决定是否调用工具，并输出最终答案

## 运行步骤

先启动 MCP 服务：

```powershell
mvn -pl mcp-service -DskipTests spring-boot:run
```

再运行联调 Demo：

```powershell
mvn -pl agent-collab-demo -DskipTests compile exec:java "-Dexec.mainClass=org.sn.demo.toy.springai.SpringAiMcpOllamaToolCallingToy"
```

## 配置文件

配置文件在：

- `agent-collab-demo/src/main/resources/mcp-ollama.properties`

关键配置：

- `toy.mcp.ollama.baseUrl`
- `toy.mcp.ollama.model`
- `toy.mcp.ollama.temperature`
- `toy.mcp.server.url`
- `toy.mcp.ollama.prompt`

说明：

- `toy.mcp.ollama.baseUrl` 指向 Ollama 的 OpenAI-compatible 地址
- `toy.mcp.server.url` 指向 `mcp-service`

## 调用流程

简化后的流程如下：

1. `SpringAiMcpOllamaToolCallingToy` 启动 Spring 上下文
2. 通过 Spring AI MCP Client 连接 `mcp-service`
3. 从容器中拿到 `mcpToolCallbacks`
4. 把远程工具包装成带日志的 `ToolCallbackProvider`
5. 用 `ChatClient` 调用 Ollama
6. 模型决定是否调用工具
7. 如果模型返回工具调用：
   - Spring AI 执行对应 `ToolCallback`
   - `ToolCallback` 实际通过 MCP 调用 `mcp-service`
   - `mcp-service` 执行工具方法并返回结果
8. 模型根据工具结果继续生成最终回答

## 关键日志

这个 Demo 主要看 4 类日志。

### 1. Ollama 请求日志

在 `SpringAiMcpOllamaToolCallingToy` 里打印：

- `Ollama 连接信息`
- `[OLLAMA] 请求地址`
- `[OLLAMA] 使用模型`
- `[OLLAMA] 本轮可用工具`
- `[OLLAMA] 请求体预览`
- `[OLLAMA] 响应体预览`

这些日志用于看：

- 当前请求打到哪个 Ollama 地址
- 本轮有哪些 `messages`
- 注册给模型的 `tools` 是什么
- 响应里是否有 `toolCalls`

### 2. 模型层日志

在 `LoggingChatModel` 里打印：

- `[LLM] 开始调用模型`
- `[LLM] 本轮发送给模型的消息`
- `[LLM] 模型参数`
- `[LLM] 模型响应摘要`

这些日志用于看：

- 发给模型的 prompt 是什么
- 最终返回里有没有工具调用

注意：

- 这里目前只能看到“外层一次调用”的摘要
- Spring AI 内部如果做了多轮 tool loop，这里不会逐轮细拆

### 3. 模型决定调用工具的日志

在 `LoggingToolCallback` 里打印：

- `[模型->工具] 模型决定调用工具`
- `[模型->工具] 工具参数 JSON`
- `[工具->模型] 工具执行完成`
- `[工具->模型] 工具返回结果`

这些日志用于看：

- 模型最终决定调用哪个工具
- 模型传给工具的参数是什么
- 工具返回了什么

### 4. MCP 服务端工具日志

在 `mcp-service` 的 `DemoMcpTools` 里打印：

- `[mcp-tool] 开始执行 ...`
- `[mcp-tool] ... 执行完成`

这些日志用于看：

- 远端 MCP 服务到底有没有真的收到调用
- 服务端实际执行的参数和返回值是什么

## 为什么模型调用次数可能不止一次

代码里只写了一次：

```java
chatClient.prompt()
    .system(systemPrompt)
    .user(userPrompt)
    .toolCallbacks(loggingTools)
    .call()
    .content();
```

但内部不一定只请求 Ollama 一次。

原因是 Tool Calling 通常是一个循环：

1. 先问模型要不要调工具
2. 模型返回工具调用
3. 框架执行工具
4. 再把工具结果发回模型
5. 模型继续判断是否还要再调工具
6. 最后才输出最终答案

所以：

- 业务代码里看起来是 1 次
- 实际对 Ollama 的请求可能是 2 次、3 次或更多

## 当前 Demo 的边界

这个示例适合学习链路，但还有两个边界：

1. `LoggingChatModel` 现在打印的是“外层模型调用摘要”，不是 Spring AI 内部每一轮 tool loop 的完整明细
2. `[OLLAMA] 请求体预览` 和 `[OLLAMA] 响应体预览` 是教学用结构化预览，不是底层 HTTP 原始字节流

如果后面要继续增强，建议的方向是：

- 手写 tool loop，把每一轮模型调用拆开打印
- 把每一轮 `messages / tool_calls / tool_results` 都单独编号输出
- 再补一份时序图文档
