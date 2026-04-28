export const agentSteps = [
  "识别报账意图",
  "拉取人员与组织信息",
  "校验影像与发票材料",
  "调用 MCP 工具上传附件",
  "生成并提交报账单"
];

export const overviewMetrics = [
  { label: "模型接入", value: "5", detail: "智谱、千问、Ollama 等统一封装" },
  { label: "API 成本", value: "-70%", detail: "简单对话优先走本地 Ollama" },
  { label: "问答准确率", value: "+45%", detail: "RAG 知识库检索后对比纯大模型" },
  { label: "记忆恢复率", value: "99%+", detail: "MySQL + Redis 持久化上下文" }
];

export const architectureLayers = [
  {
    name: "交互接入层",
    stack: "WebSocket / HTTP / SSE",
    points: ["chat-gateway-server 统一接入会话", "用户侧与顾问侧共用 sessionId 桥接", "实时推送 AI 应答、系统状态与转人工事件"]
  },
  {
    name: "AI 编排层",
    stack: "Spring AI / Router / Tool Calling",
    points: ["意图识别后路由到 RAG、报账 Agent 或人工顾问", "支持多模型切换与统一调用接口", "MCP 工具执行结果可回写 Agent 轨迹"]
  },
  {
    name: "知识检索层",
    stack: "ETL / Milvus / 前索引策略",
    points: ["支持摘要、父子块、假设问题、元数据四类前索引", "文档上传后走分段、预览、发布、向量化全链路", "命中结果带来源块回溯与检索策略配置"]
  },
  {
    name: "业务支撑层",
    stack: "MySQL / Redis / RocketMQ / MCP",
    points: ["会话记忆、工单流转、Agent 日志统一落库", "知识发布异步消费，降低主链路时延", "业务系统能力通过标准化工具接口暴露给 Agent"]
  }
];

export const resumeHighlights = [
  "Spring Cloud 微服务架构承载企业 AI 客服与业务智能体一体化平台。",
  "Spring AI 统一接入多模型，按场景动态切换，提高效果并压降推理成本。",
  "完整 RAG 链路覆盖文档 ETL、向量存储、自动标签、重排与命中溯源。",
  "基于 MCP Server 的工具调用机制打通上传影像、报账生成、查询等业务动作。",
  "ChatMemory + Advisor 持久化多轮对话，在服务重启后恢复上下文。 ",
  "复杂 SQL 查询分析能力为 Agent 提供高并发、可优化的数据支撑。"
];

export const capabilityCards = [
  {
    title: "企业知识问答",
    description: "支持制度、流程、FAQ 与案例文档接入，面向企业内部知识查询与业务咨询场景。",
    tags: ["RAG", "Milvus", "重排", "热词统计"]
  },
  {
    title: "业务 Agent 执行",
    description: "面向报账等流程任务，通过工具调用把自然语言请求转换成可执行的业务步骤。",
    tags: ["ReAct", "MCP", "流程编排", "步骤审计"]
  },
  {
    title: "转人工协同",
    description: "当命中低置信度或用户主动要求时，系统可把会话桥接到人工顾问继续处理。",
    tags: ["WebSocket", "会话桥接", "工单流转", "状态同步"]
  }
];

export const moduleMap = [
  { name: "system-server", responsibility: "知识库后台、检索策略、热词与人工顾问工单管理" },
  { name: "chat-gateway-server", responsibility: "HTTP / SSE / WebSocket 聊天入口与会话编排" },
  { name: "ai-agent-service", responsibility: "意图路由、RAG 检索、Agent 执行与 MCP 工具集成" },
  { name: "mcp-service", responsibility: "标准化工具服务，向 Agent 暴露业务能力" },
  { name: "integration-adapter-service", responsibility: "外部业务系统与第三方能力适配" }
];
