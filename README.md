# SN AI Platform

山能数科内部 AI 数字化升级项目，定位为“AI 智能客服 + 业务智能体”一体化平台。系统面向企业知识查询、业务咨询和流程自动化处理场景，支持用户通过对话方式完成知识问答、业务咨询、转人工协同和业务流程执行。

## 项目亮点

- 基于 `Spring Cloud` 构建多模块微服务，统一承接知识库、聊天网关、Agent 编排、MCP 工具服务和业务适配层。
- 基于 `Spring AI` 统一接入多模型，支持智谱、千问、Ollama 等模型切换，简单问答优先走本地模型，API 调用成本降低约 `70%`。
- 构建完整 `RAG` 链路，覆盖文档 ETL、分段、摘要索引、父子块索引、假设问题索引、元数据索引、向量存储和检索重排，知识问答准确率相比纯大模型提升约 `45%`。
- 通过 `WebSocket` 实现实时多轮对话与转人工桥接，支持用户侧和顾问侧基于同一 `sessionId` 协同处理会话。
- 通过 `MCP Server + Tool Calling` 暴露上传影像、报账生成、查询等业务能力，打通“自然语言 -> Agent -> 业务系统执行”链路。
- 通过 `MySQL + Redis` 实现会话记忆持久化，服务重启后上下文恢复率达到 `99%+`。

## 系统架构

### 1. 交互接入层

- `chat-gateway-server`
- 提供 HTTP / SSE / WebSocket 聊天入口
- 负责会话编排、消息推送、转人工桥接

### 2. AI 编排层

- `ai-agent-service`
- 负责意图识别、RAG 检索、Agent 执行、MCP 工具调用
- 支持业务场景路由到知识问答、报账 Agent、人工顾问等能力

### 3. 知识库与运营层

- `system-server`
- 提供知识目录、文档上传、分片预览、检索策略配置、热词统计、人工顾问工单管理

### 4. 工具与集成层

- `mcp-service`
- `integration-adapter-service`
- 对外部业务系统能力进行标准化封装，供 Agent 通过工具调用执行

## 模块说明

- `sn-platform-common`: 公共 DTO、枚举、基础类型
- `system-server`: 知识库后台与人工顾问管理
- `chat-gateway-server`: 聊天网关与 WebSocket 会话入口
- `ai-agent-service`: RAG、Agent 编排、MCP 工具执行
- `mcp-service`: MCP 工具服务
- `integration-adapter-service`: 外部系统适配层
- `agent-collab-demo`: Agent 协同演示模块
- `frontend-web`: 前端演示台，包含项目总览、知识库后台、聊天与报账 Agent 页面

## 当前已实现能力

### 知识库管理

- 知识目录增删改查
- 文档上传、分段预览、分片策略配置
- 发布任务与异步向量化索引
- 热词统计与检索策略管理

### 智能客服

- 多轮会话
- 意图识别
- RAG 检索问答
- 来源溯源展示
- 转人工协同

### 业务 Agent

- 报账流程任务编排
- 工具调用轨迹记录
- Agent 执行日志落库
- 面向业务系统的标准化工具调用接口

## 技术栈

- `Java 21`
- `Spring Boot 3`
- `Spring Cloud`
- `Spring AI`
- `WebSocket / SSE`
- `MySQL`
- `Redis`
- `RocketMQ`
- `Milvus`
- `MCP`

## 构建

```bash
mvn clean verify
```

## 启动

```bash
mvn -pl mcp-service spring-boot:run
mvn -pl system-server spring-boot:run
mvn -pl chat-gateway-server spring-boot:run
mvn -pl ai-agent-service spring-boot:run
mvn -pl integration-adapter-service spring-boot:run
```

前端单独启动：

```bash
cd frontend-web
npm install
npm run dev
```

## 演示建议

建议按下面顺序演示：

1. 项目总览页：讲业务目标、系统架构、量化结果。
2. 后台管理页：演示知识目录、文档上传、分片配置、发布任务。
3. 聊天室页：演示知识问答、来源溯源、转人工桥接。
4. 报账 Agent 页：演示 Agent 如何通过工具调用完成业务流程。
