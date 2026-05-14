# SN AI Platform

山能数科内部 AI 数字化升级演示项目，当前实现聚焦三条主链路：

- 知识库管理：目录、文档上传、分段预览、分片配置、发布索引、热词和检索策略。
- 智能客服：聊天室、意图识别、知识库 RAG 问答、流式输出、溯源展示、转人工桥接。
- 智能报账：基于 LangGraph4j 的流程状态机，通过 MCP mock 工具完成用户校验、公司/成本中心/利润中心选择、影像选择、金额确认和单据创建。

## 当前模块

| 模块 | 端口 | 说明 |
| --- | ---: | --- |
| `system-server` | 7771 | 知识库后台、文档管理、发布任务、热词、检索策略、人工工单管理 |
| `chat-gateway-server` | 7772 | 聊天 REST/WebSocket 入口、会话落库、转人工桥接、RAG 流式事件转发 |
| `ai-agent-service` | 7773 | 意图路由、RAG 检索与生成、知识索引、报账流程、MCP 调用 |
| `integration-adapter-service` | 7774 | 外部系统适配层预留 |
| `mcp-service` | 7775 | Spring AI MCP Server，提供报账流程 mock 工具 |
| `frontend-web` | 7776 | React + Vite 前端演示台 |
| `sn-platform-common` | - | 公共枚举、DTO 和知识库类型 |
| `agent-collab-demo` | - | 独立 Agent 协同/MCP 学习演示模块 |

## 主要能力

### 知识库

- 目录增删改查：`/api/kb/directories`
- 文档上传、预览、保存、发布：`/api/kb/documents/*`
- 分片模式：固定长度、句子、递归、标题结构、父子块等，具体以 `frontend-web/src/App.jsx` 和 `system-server` DTO 为准。
- 发布后由 `system-server` 调用 `ai-agent-service` 的 `/internal/index/publish-task` 建立向量索引。
- 当前默认向量库为 Milvus，配置在 `ai-agent-service/src/main/resources/application.yml`。

### 聊天室

- REST 入口：`POST http://localhost:7772/api/chat/send`
- WebSocket 入口：`ws://localhost:7772/ws/chat`
- 聊天室左侧需要选择知识库/目录；前端会把选中的目录 ID 作为 `knowledgeBaseId` 传给网关。
- 普通知识问答走 RAG 流式输出：`chat-gateway-server` 先调用路由，确认是 `GENERAL_QA` 后转发 `ai-agent-service` 的 SSE 事件。
- 当前消息区只展示本轮新消息；历史消息通过“恢复记录”加载到独立的历史区域，默认收起。
- 转人工后同一 `conversationId` 下用户侧和顾问侧通过 WebSocket 桥接。

### RAG 问答

- 管理端流式调试接口：`POST http://localhost:7773/api/admin/rag/stream`
- 会话列表：`GET http://localhost:7773/api/admin/rag/sessions`
- 会话消息：`GET http://localhost:7773/api/admin/rag/sessions/{conversationId}/messages`
- 生成回答时会带入 `ConversationHistoryService.ChatMemoryContext`，但知识库检索仍以当前问题和 `knowledgeBaseId` 为主，避免历史内容污染召回。

### 智能报账

报账流程在 `ai-agent-service` 内部维护状态，核心服务包括：

- `ExpenseFlowService`
- `ExpenseLangGraphService`
- `McpToolExecutorService`

MCP mock 工具由 `mcp-service` 提供，当前包含用户校验、公司列表、成本中心、利润中心、影像列表、发票解析、单据创建等能力。通讯费报销可以通过 mock 数据走完整流程。

## 本地依赖

项目代码默认依赖以下本地服务或环境变量：

- JDK 21
- Maven 3.9+
- Node.js 18+
- MySQL：`sn_platform_system`、`sn_platform_chat`、`sn_platform_agent`
- RabbitMQ：知识发布任务使用
- Milvus：RAG 向量检索使用
- MinIO：知识库文档文件存储使用
- Ollama：默认 chat/embedding 模型，见 `OLLAMA_BASE_URL`、`OLLAMA_CHAT_MODEL`、`OLLAMA_EMBED_MODEL`
- Nacos：可选配置中心/注册中心，`mcp-service` 默认关闭 Nacos 注册和配置

MySQL 初始化脚本在 `deploy/sql/mysql` 下。各服务也配置了 `spring.sql.init.mode=always`，本地联调时会加载模块内 migration SQL。

## 启动顺序

建议先启动基础设施：MySQL、RabbitMQ、Milvus、MinIO、Ollama。Nacos 可选。

后端：

```bash
mvn -pl mcp-service -DskipTests spring-boot:run
mvn -pl system-server -DskipTests spring-boot:run
mvn -pl ai-agent-service -DskipTests spring-boot:run
mvn -pl chat-gateway-server -DskipTests spring-boot:run
mvn -pl integration-adapter-service -DskipTests spring-boot:run
```

前端：

```bash
cd frontend-web
npm install
npm run dev
```

访问：`http://localhost:7776`

## 常用验证命令

```bash
mvn -pl system-server -am -DskipTests compile
mvn -pl ai-agent-service -am -DskipTests compile
mvn -pl chat-gateway-server -am -DskipTests compile
mvn -pl mcp-service -am -DskipTests compile

cd frontend-web
npm run build
```

## 演示路径

1. 后台管理：创建目录，上传文档，配置分片，发布知识。
2. 知识库问答：在后台管理的知识库问答页选择目录，验证流式 RAG 和溯源。
3. 聊天室：选择同一目录，验证普通问答的流式输出和历史记录收起展示。
4. 转人工：勾选转人工或输入转人工诉求，使用同一会话 ID 以顾问身份接入。
5. 智能报账：在聊天室输入报账诉求，按前端交互卡片完成通讯费报销流程。

## 文档说明

- `README.md`、模块 README 和 `需求文档/README.md` 描述当前实现口径。
- `需求文档` 下的早期分析文档保留为需求来源和设计背景，不代表当前代码已经全部实现。
- `agent-collab-demo` 是独立学习/演示模块，不参与主链路启动。
