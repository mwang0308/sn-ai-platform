# mcp-service

一个独立运行的 Spring AI MCP Server 模块。

这个模块的职责：

- 统一发布项目内可复用的 MCP 工具
- 作为独立 Spring Boot 进程运行
- 供 `agent-collab-demo` 或其它模块通过 MCP Client 调用

## 运行

在仓库根目录执行：

```powershell
mvn -pl mcp-service -DskipTests spring-boot:run
```

默认端口：

- `7775`

## 当前工具

- `echo`
- `add`
- `now`
- `expense_invoice_parse`
- `expense_create`
