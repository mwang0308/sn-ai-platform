# 程序中使用 MCP 的代码编写过程

## 1. 实现目标

基于 Spring AI 完成一条完整链路：

- 独立模块发布 MCP 服务
- 在程序中作为 MCP Client 连接该服务
- 把远程 MCP 工具交给大模型
- 由大模型决定是否调用工具并完成回答

## 2. 模块拆分

- `mcp-service`
  负责发布 MCP 服务和工具
- `agent-collab-demo`
  负责连接 MCP 服务，并结合 Ollama 完成 Tool Calling

## 3. 服务端编写

### 3.1 新增模块

在根 `pom.xml` 中注册：

```xml
<module>mcp-service</module>
```

### 3.2 引入依赖

`mcp-service` 主要依赖：

- `spring-boot-starter-web`
- `spring-ai-starter-mcp-server-webmvc`

### 3.3 编写启动类

启动类：

- `org.sn.mcp.service.McpServiceApplication`

作用：

- 启动独立 Spring Boot 服务
- 对外暴露 MCP 服务端点

### 3.4 编写工具类

工具类：

- `org.sn.mcp.service.tool.DemoMcpTools`

示例工具：

- `echo`
- `add`
- `now`

工具方法使用 `@Tool` 标注。

### 3.5 注册工具

配置类：

- `org.sn.mcp.service.config.McpToolConfiguration`

通过 `MethodToolCallbackProvider` 把工具类注册为 `ToolCallbackProvider`，让 MCP Server 能识别这些工具。

## 4. 客户端编写

### 4.1 引入 MCP Client 依赖

`agent-collab-demo` 增加：

- `spring-ai-starter-mcp-client`

### 4.2 先验证纯 MCP 调用

示例类：

- `org.sn.demo.toy.springai.SpringAiMcpClientToy`

作用：

- 连接 `mcp-service`
- 查询工具列表
- 直接调用工具

这一步先验证 MCP 服务是否连通。

## 5. 接入大模型

### 5.1 使用 Ollama

示例类：

- `org.sn.demo.toy.springai.SpringAiMcpOllamaToolCallingToy`

配置文件：

- `agent-collab-demo/src/main/resources/mcp-ollama.properties`

主要配置：

- Ollama 地址
- Ollama 模型名
- MCP 服务地址

### 5.2 获取远程工具

从 Spring 容器中获取：

- `mcpToolCallbacks`

它表示远程 MCP 工具在当前程序中的 `ToolCallbackProvider` 包装。

### 5.3 注册给模型

核心调用方式：

```java
chatClient.prompt()
    .system(systemPrompt)
    .user(userPrompt)
    .toolCallbacks(loggingTools)
    .call()
    .content();
```

关键点是：

```java
.toolCallbacks(loggingTools)
```

表示把远程 MCP 工具交给模型，让模型按需调用。

## 6. 关键日志

为了观察交互过程，代码里增加了三层日志：

- `[OLLAMA]`
  打印模型地址、模型名、请求体预览、响应体预览
- `[LLM]`
  打印发送给模型的消息和模型响应摘要
- `[模型->工具]` / `[工具->模型]`
  打印模型决定调用哪个工具、参数是什么、返回结果是什么

服务端 `mcp-service` 里还有：

- `[mcp-tool]`
  打印工具实际执行情况

## 7. 实际调用关系

当前实现不是模型直接调用 MCP，而是通过 Spring AI 完成中转：

`模型 -> ToolCallback -> MCP Client -> mcp-service`

也就是：

1. 程序把问题和工具定义发给模型
2. 模型返回要调用的工具和参数
3. Spring AI 执行 `ToolCallback`
4. `ToolCallback` 通过 MCP Client 调用远程服务
5. 工具结果返回给模型
6. 模型输出最终答案

## 8. 实现顺序总结

整个代码编写顺序可以概括为：

1. 新建 `mcp-service` 模块
2. 编写并注册 MCP 工具
3. 在 `agent-collab-demo` 中接入 MCP Client
4. 先写纯 MCP 调用示例
5. 再接入 Ollama
6. 把 MCP 工具注册给模型
7. 增加日志，观察模型、工具、MCP 服务三层交互
