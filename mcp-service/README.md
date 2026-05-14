# mcp-service

`mcp-service` 是项目内共用的 Spring AI MCP Server，默认端口 `7775`。`ai-agent-service` 通过 SSE MCP Client 连接它，用于报账流程里的工具调用。

## 启动

在仓库根目录执行：

```powershell
mvn -pl mcp-service -DskipTests spring-boot:run
```

默认地址：

- SSE endpoint：`http://127.0.0.1:7775/sse`
- message endpoint：`http://127.0.0.1:7775/mcp/messages`

`mcp-service` 的 Nacos 注册和配置默认关闭，见 `src/main/resources/application.yml`：

- `NACOS_DISCOVERY_ENABLED=false`
- `NACOS_DISCOVERY_REGISTER_ENABLED=false`
- `NACOS_CONFIG_ENABLED=false`

## 当前工具

基础演示工具：

- `echo`
- `add`
- `now`

报账流程工具：

- `expense_user_validate`：用户校验。
- `expense_company_list`：公司 mock 列表。
- `expense_cost_center_list`：成本中心 mock 列表。
- `expense_profit_center_list`：利润中心 mock 列表。
- `expense_image_list`：票据/影像 mock 列表，通讯费场景包含中国移动、中国联通、中国电信等示例。
- `expense_application_list`：事前申请单 mock 列表。
- `expense_invoice_parse`：发票金额解析，支持 mock 影像 ID、供应商关键字、金额文本兜底。
- `expense_create`：创建报账单 mock 返回。

## 调用链路

1. 用户在聊天室发起报账诉求。
2. `chat-gateway-server` 调用 `ai-agent-service`。
3. `ExpenseLangGraphService` 根据流程步骤决定下一步。
4. `McpToolExecutorService` 调用 MCP 工具，并兼容 Spring AI MCP 返回的 `content/text` 包装结构。
5. 前端根据返回的 `payload.mode` 渲染选择卡片或确认控件。

## 注意

- 该模块当前主要服务联调和演示，工具数据是 mock，不对接真实财务系统。
- 启动报账流程前应先启动 `mcp-service`，否则 `ai-agent-service` 的 MCP 工具调用会失败。
