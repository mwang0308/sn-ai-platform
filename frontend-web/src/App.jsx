import { useEffect, useState } from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import {
  agentSteps,
  architectureLayers,
  capabilityCards,
  moduleMap,
  overviewMetrics
} from "./mockData";

const KB_API = "http://localhost:7771/api/kb";
const HUMAN_API = "http://localhost:7771/api/human/tickets";
const CHAT_API = "http://localhost:7772/api/chat";
const GATEWAY_HUMAN_API = "http://localhost:7772/api/gateway/human/tickets";
const RAG_STREAM_API = "http://localhost:7773/api/admin/rag/stream";
const RAG_SESSION_API = "http://localhost:7773/api/admin/rag/sessions";

const normalizeKbQaText = (text) => String(text || "")
  .replace(/\r/g, "")
  .replace(/<br\s*\/?>/gi, "\n")
  .replace(/&nbsp;/gi, " ");

const renderKbQaMessageBody = (text, streaming = false) => {
  const source = normalizeKbQaText(text);
  if (!source.trim()) {
    return streaming ? <p>正在生成回答<span className="streaming-cursor" /></p> : <p>（空响应）</p>;
  }
  return (
    <>
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          pre: ({ children }) => <pre className="kb-qa-code-block">{children}</pre>,
          code: ({ inline, className, children, ...props }) => {
            const match = /language-(\w+)/.exec(className || "");
            if (inline) {
              return <code {...props}>{children}</code>;
            }
            return (
              <code {...props}>
                {match ? <span className="kb-qa-code-lang">{match[1]}</span> : null}
                {children}
              </code>
            );
          },
          table: ({ children }) => (
            <div className="kb-qa-table-wrap">
              <table className="kb-qa-table">{children}</table>
            </div>
          )
        }}
      >
        {source}
      </ReactMarkdown>
      {streaming ? <span className="streaming-cursor" /> : null}
    </>
  );
};

const createKbQaMessageId = (prefix = "msg") => `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
const createKbQaStepId = () => `step-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
const groupKbQaSteps = (steps) => {
  const isImportantSubstep = (message) => {
    const text = String(message || "");
    return text.includes("正在调用模型生成二次召回问题")
      || text.includes("问题改写完成")
      || text.includes("回退规则改写")
      || text.includes("按第 1 个改写问题召回")
      || text.includes("按第 2 个改写问题召回")
      || text.includes("按第 3 个改写问题召回")
      || text.includes("按第 4 个改写问题召回")
      || text.includes("正在融合多问题召回结果")
      || text.includes("正在调用模型整理知识证据")
      || text.includes("知识证据整理完成")
      || text.includes("证据整理失败")
      || text.includes("回退规则压缩")
      || text.includes("模型开始流式输出回答");
  };
  const groups = [];
  let currentGroup = null;
  (steps || []).forEach((step) => {
    const message = String(step?.message || "");
    const majorMatch = message.match(/^步骤\s*(\d+\/\d+)[:：]\s*(.*)$/);
    if (majorMatch) {
      currentGroup = {
        id: step.id,
        type: step.type || "status",
        order: majorMatch[1],
        title: majorMatch[2] || message,
        time: step.time,
        children: []
      };
      groups.push(currentGroup);
      return;
    }
    if (!currentGroup) {
      currentGroup = {
        id: `${step.id}-group`,
        type: "status",
        order: "准备",
        title: "准备阶段",
        time: step.time,
        children: []
      };
      groups.push(currentGroup);
    }
    if (isImportantSubstep(message)) {
      currentGroup.children.push(step);
    }
  });
  return groups;
};

const groupKbQaRounds = (messages) => {
  const rounds = [];
  let pendingUser = null;
  (messages || []).forEach((message) => {
    if (message?.role === "user") {
      pendingUser = message;
      return;
    }
    if (message?.role === "assistant") {
      rounds.push({
        id: message.id || createKbQaMessageId("round"),
        user: pendingUser,
        assistant: message
      });
      pendingUser = null;
    }
  });
  return rounds;
};

const adminSections = [
  { key: "directory", label: "目录管理" },
  { key: "hotwords", label: "热词搜索" },
  { key: "config", label: "检索策略" },
  { key: "advisor", label: "人工顾问" },
  { key: "publish", label: "发布任务" }
];

const viewTabs = [
  { key: "overview", label: "项目总览" },
  { key: "admin", label: "后台管理" },
  { key: "chat", label: "聊天室" },
  { key: "expense", label: "报账Agent" }
];

const emptyStrategy = {
  strategyCode: "",
  name: "",
  retrievalMode: "HYBRID",
  fileRetrievalMode: "SEGMENT_LOCATE",
  scopeType: "GLOBAL",
  scopeId: "",
  recallTopK: 8,
  candidateTopK: 30,
  rerankTopN: 8,
  similarityThreshold: 0.62,
  enableQueryRewrite: true,
  enableMultiQuery: true,
  enableRerank: true,
  enableCompress: true,
  description: "",
  tags: ""
};

const chunkingModeOptions = [
  { value: "SENTENCE", label: "按句子", desc: "按句子和语义停顿切分，适合问答型文档和制度说明。" },
  { value: "SIZE", label: "按大小", desc: "按固定长度切分，适合通用文本和快速建库场景。" },
  { value: "RECURSIVE", label: "递归分片", desc: "先按段落再按句子递进切分，兼顾稳定性和上下文完整度。" },
  { value: "DOCUMENT_STRUCTURE", label: "文档结构", desc: "优先按标题、章节、条款等结构切分，适合规章制度和手册。" },
  { value: "DELIMITER", label: "分隔符分片", desc: "按自定义分隔符切分，适合按换行、双换行或特殊标记组织的文档。" },
  { value: "PARENT_CHILD", label: "父子分片", desc: "保留父块语境并拆出子块，适合长制度、FAQ 和复杂条款。" }
];

const frontIndexOptions = [
  { value: "SUMMARY", label: "摘要索引", desc: "向量库存摘要，原文块单独保存，通过 source chunk 回溯完整正文。" },
  { value: "PARENT_CHILD", label: "父子索引", desc: "父块保留完整上下文，子块进入向量库做召回，命中后回填父块。" },
  { value: "HYPOTHETICAL_QUESTION", label: "假设性问题索引", desc: "为每个源块生成多个问题向量，适合处理问法和原文表达不一致的场景。" },
  { value: "METADATA", label: "元数据索引", desc: "先打标签再做语义检索，适合需要按时间、主题、作者等条件过滤的知识库。" }
];

const fileRetrievalModeOptions = [
  { value: "SEGMENT_LOCATE", label: "片段定位", desc: "按分段或片段定位原文，适合按句子、按大小、递归分片场景。" },
  { value: "SECTION_NAVIGATION", label: "章节导航", desc: "优先回到章节和标题结构，适合按文档结构分片场景。" },
  { value: "PARENT_CONTEXT", label: "父块回填", desc: "命中子块后回填父块语境，适合父子分片和长文档处理。" }
];

const retrievalModeOptions = [
  { value: "SUMMARY_INDEX", label: "摘要索引" },
  { value: "PARENT_CHILD_INDEX", label: "父子索引" },
  { value: "HYPOTHETICAL_QUESTION_INDEX", label: "假设性问题索引" },
  { value: "METADATA_INDEX", label: "元数据索引" },
  { value: "HYBRID", label: "混合检索" },
  { value: "FILE_MANAGER", label: "文件管理检索" }
];

const documentStatusLabels = {
  SAVED: "已保存",
  PUBLISHING: "发布中",
  PUBLISHED: "已发布",
  PROCESSING: "处理中",
  SUCCESS: "成功",
  FAILED: "失败",
  DRAFT: "草稿"
};

const formatDateTime = (value) => {
  if (!value) return "-";
  const raw = String(value).trim();
  const directMatch = raw.match(/^(\d{4})-(\d{2})-(\d{2})[T\s](\d{2}):(\d{2})(?::(\d{2}))?/);
  if (directMatch && !/[zZ]|[+-]\d{2}:\d{2}$/.test(raw)) {
    const [, year, month, day, hour, minute, second = "00"] = directMatch;
    return `${year}-${month}-${day} ${hour}:${minute}:${second}`;
  }
  const date = new Date(raw);
  if (Number.isNaN(date.getTime())) return String(value);
  const pad = (n) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
};

const formatDocumentStatus = (status) => {
  if (!status) return "-";
  return documentStatusLabels[status] || status;
};

const countPreviewLines = (value) => {
  if (!value) return 0;
  return String(value)
    .split("\n")
    .map((line) => line.trim())
    .filter(Boolean).length;
};

const groupParentChildPreviews = (previews) => {
  const groups = [];
  const parentMap = new Map();
  (Array.isArray(previews) ? previews : []).forEach((item, index) => {
    const role = item?.role || "";
    const parentRef = item?.parentRef || "";
    if (role === "parent") {
      const group = { parent: item, children: [] };
      groups.push(group);
      if (parentRef) parentMap.set(parentRef, group);
      return;
    }
    if (role === "child" && parentRef && parentMap.has(parentRef)) {
      parentMap.get(parentRef).children.push(item);
      return;
    }
    groups.push({ parent: null, children: [item], key: `orphan-${index}` });
  });
  return groups;
};

const formatParentChildPreviewTitle = (childNo) => `子片 ${childNo}`;

const recommendFileRetrievalMode = (chunkingMode) => {
  switch (chunkingMode) {
    case "DOCUMENT_STRUCTURE":
      return "SECTION_NAVIGATION";
    case "PARENT_CHILD":
      return "PARENT_CONTEXT";
    default:
      return "SEGMENT_LOCATE";
  }
};

const defaultChunkForm = {
  chunkingMode: "SIZE",
  frontIndexType: "SUMMARY",
  fileRetrievalMode: "SEGMENT_LOCATE",
  sourceChunkSize: 1200,
  sourceChunkOverlap: 160,
  minChunkLength: 120,
  parentChunkSize: 1600,
  parentOverlap: 180,
  childChunkSize: 480,
  childOverlap: 60,
  delimiter: "\\n",
  summarySentenceCount: 3,
  hypotheticalQuestionCount: 3,
  vectorRecallCount: 4
};

const chunkingFieldGroups = {
  SENTENCE: [
    { key: "sourceChunkSize", label: "源块长度", help: "摘要索引前先切原文块，控制单次摘要的上下文窗口。" },
    { key: "sourceChunkOverlap", label: "源块重叠", help: "按句子聚合时保留上下文，避免切断问答和定义。" },
    { key: "minChunkLength", label: "最小长度", help: "过滤掉过短句子块，减少碎片化结果。" }
  ],
  SIZE: [
    { key: "sourceChunkSize", label: "分片长度", help: "按固定字符长度切分，是最通用的分片控制项。" },
    { key: "sourceChunkOverlap", label: "分片重叠", help: "相邻分片保留重复内容，减少跨段断裂。" },
    { key: "minChunkLength", label: "最小长度", help: "过滤掉过短尾块，减少噪声分片。" }
  ],
  RECURSIVE: [
    { key: "sourceChunkSize", label: "目标长度", help: "优先按段落收敛，不够再递归细分到句子级。" },
    { key: "sourceChunkOverlap", label: "重叠长度", help: "递归切分后为相邻块补一些上下文。" },
    { key: "minChunkLength", label: "最小长度", help: "避免递归后出现过短碎片。" }
  ],
  DOCUMENT_STRUCTURE: [
    { key: "sourceChunkSize", label: "结构块上限", help: "单个章节过长时，按该长度继续拆分。" },
    { key: "sourceChunkOverlap", label: "结构块重叠", help: "跨章节边界时补足少量上下文。" },
    { key: "minChunkLength", label: "最小长度", help: "过滤掉只有标题的过短结构块。" }
  ],
  DELIMITER: [
    { key: "delimiter", label: "分隔符", help: "支持直接填写 \\n、\\n\\n、--- 等分隔符文本。", inputType: "text", placeholder: "\\n" },
    { key: "minChunkLength", label: "最小长度", help: "过滤掉按分隔符切完后过短的片段。" }
  ],
  PARENT_CHILD: [
    { key: "parentChunkSize", label: "父块长度", help: "父块保留完整语境，命中子块后回填给 LLM。" },
    { key: "parentOverlap", label: "父块重叠", help: "跨章节或跨条款时保留连续上下文。" },
    { key: "childChunkSize", label: "子块长度", help: "子块进入向量检索，建议明显小于父块。" },
    { key: "childOverlap", label: "子块重叠", help: "避免子块切断条件、定义和列举项。" }
  ]
};

const frontIndexFieldGroups = {
  SUMMARY: [
    { key: "summarySentenceCount", label: "摘要句数", help: "每个源块生成的摘要句数上限。" }
  ],
  HYPOTHETICAL_QUESTION: [
    { key: "hypotheticalQuestionCount", label: "问题数量", help: "每个源块生成多少个假设性问题向量。" }
  ],
  METADATA: [
    { key: "vectorRecallCount", label: "向量召回个数", help: "元数据索引在问答检索阶段返回的目标片段数。" }
  ]
};

function App() {
  const [activeView, setActiveView] = useState("overview");
  return (
    <div className="app">
      <header className="header">
        <div>
          <div className="header-title">山能数科内部 AI 数字化升级平台</div>
          <div className="header-subtitle">企业知识查询、业务咨询、RAG 检索、MCP 工具调用与转人工协同的一体化系统</div>
        </div>
        <div className="nav-buttons">
          {viewTabs.map((tab) => (
            <button key={tab.key} className={activeView === tab.key ? "active" : ""} onClick={() => setActiveView(tab.key)}>
              {tab.label}
            </button>
          ))}
        </div>
      </header>
      {activeView === "overview" && <OverviewView />}
      {activeView === "admin" && <AdminView />}
      {activeView === "chat" && <ChatView />}
      {activeView === "expense" && <ExpenseView />}
    </div>
  );
}

function OverviewView() {
  const stackTags = ["Spring Cloud", "Spring AI", "RAG", "Milvus", "MCP", "WebSocket", "RocketMQ", "Redis", "MySQL"];
  const deliverySteps = [
    {
      title: "接入",
      desc: "统一承接 Web、顾问端与业务入口的会话请求",
      accent: "WebSocket / HTTP / SSE"
    },
    {
      title: "理解",
      desc: "意图识别后把请求路由到知识问答、业务 Agent 或人工协同",
      accent: "Router / Prompt / Tool Calling"
    },
    {
      title: "执行",
      desc: "知识检索、工具调用、工单桥接和发布链路在同一套状态流里收敛",
      accent: "RAG / MCP / Ticket / MQ"
    }
  ];

  return (
    <div className="overview-page">
      <section className="overview-shell">
        <div className="overview-hero-panel">
          <div className="overview-hero-copy">
            <span className="overview-eyebrow">Project Overview</span>
            <h1>把企业知识服务、业务 Agent 和人工顾问放进一条可执行链路</h1>
            <p>
              这套平台面向企业内部服务场景，把知识问答、流程执行、人工接管、工单追踪和工具调用
              收敛到统一会话与统一后台里，减少系统切换和流程断点。
            </p>
          </div>
          <div className="overview-hero-summary">
            <div className="overview-summary-card">
              <span className="overview-summary-label">项目定位</span>
              <strong>企业内部 AI 服务中台</strong>
              <p>统一承接知识查询、业务咨询、报账执行与转人工协同。</p>
            </div>
            <div className="overview-summary-card">
              <span className="overview-summary-label">执行闭环</span>
              <strong>问答 → 调用 → 反馈</strong>
              <p>从意图判断到工具落地、结果回写、状态留痕在同一条链路内完成。</p>
            </div>
          </div>
        </div>

        <div className="overview-metric-strip">
          {overviewMetrics.map((item) => (
            <article key={item.label} className="overview-metric-tile">
              <span className="metric-label">{item.label}</span>
              <strong>{item.value}</strong>
              <p>{item.detail}</p>
            </article>
          ))}
        </div>

        <div className="overview-stack-card">
          <div className="overview-section-head compact">
            <h2>技术底座</h2>
            <p>总览页只保留真正支撑业务闭环的关键栈，避免信息噪音。</p>
          </div>
          <div className="overview-tag-row">
            {stackTags.map((tag) => (
              <span key={tag}>{tag}</span>
            ))}
          </div>
        </div>
      </section>

      <section className="overview-section">
        <div className="overview-section-head">
          <h2>平台主线</h2>
          <p>从入口接入到最终执行，按一条稳定链路理解整个平台。</p>
        </div>
        <div className="overview-flow-grid">
          {deliverySteps.map((step, index) => (
            <article key={step.title} className="overview-flow-card">
              <div className="overview-flow-index">0{index + 1}</div>
              <div className="overview-flow-body">
                <h3>{step.title}</h3>
                <span>{step.accent}</span>
                <p>{step.desc}</p>
              </div>
            </article>
          ))}
        </div>
      </section>

      <section className="overview-section">
        <div className="overview-section-head">
          <h2>核心能力</h2>
          <p>总览页只保留三类核心能力，不把细节页内容提前堆进首页。</p>
        </div>
        <div className="capability-grid">
          {capabilityCards.map((card) => (
            <article key={card.title} className="overview-card capability-card">
              <div className="overview-card-topline" />
              <h3>{card.title}</h3>
              <p>{card.description}</p>
              <div className="overview-chip-row">
                {card.tags.map((tag) => (
                  <span key={tag} className="overview-chip">{tag}</span>
                ))}
              </div>
            </article>
          ))}
        </div>
      </section>

      <section className="overview-section">
        <div className="overview-section-head">
          <h2>系统架构</h2>
          <p>分层展示接入、编排、检索和支撑能力，方便快速判断系统边界。</p>
        </div>
        <div className="architecture-grid">
          {architectureLayers.map((layer) => (
            <article key={layer.name} className="overview-card architecture-card">
              <div className="architecture-top">
                <h3>{layer.name}</h3>
                <span>{layer.stack}</span>
              </div>
              <ul className="overview-list">
                {layer.points.map((point) => (
                  <li key={point}>{point}</li>
                ))}
              </ul>
            </article>
          ))}
        </div>
      </section>

      <section className="overview-section">
        <div className="overview-section-head">
          <h2>系统模块</h2>
          <p>总览页最后只保留模块职责映射，方便从页面回到代码结构。</p>
        </div>
        <article className="overview-card overview-list-card">
          <div className="module-list">
            {moduleMap.map((item) => (
              <div key={item.name} className="module-item">
                <strong>{item.name}</strong>
                <span>{item.responsibility}</span>
              </div>
            ))}
          </div>
        </article>
      </section>
    </div>
  );
}

function AdminView() {
  const [sysSection, setSysSection] = useState("home"); // home/directories/hotwords/config/advisor/publish/knowledge
  const [directories, setDirectories] = useState([]);
  const [hotwords, setHotwords] = useState([]);
  const [strategies, setStrategies] = useState([]);
  const [tickets, setTickets] = useState([]);
  const [publishTasks, setPublishTasks] = useState([]);
  const [newDirectoryName, setNewDirectoryName] = useState("");
  const [newDirectoryError, setNewDirectoryError] = useState("");
  const [creatingDirectory, setCreatingDirectory] = useState(null); // { name, description }
  const [creatingDirectoryError, setCreatingDirectoryError] = useState("");
  const [editingDirectory, setEditingDirectory] = useState(null); // { id, name, description }
  const [selectedDirectory, setSelectedDirectory] = useState(null);
  const [activeDirectoryId, setActiveDirectoryId] = useState("");
  const [activeDirectoryDocs, setActiveDirectoryDocs] = useState([]);
  const [docsBusy, setDocsBusy] = useState(false);
  const [docsTip, setDocsTip] = useState(null); // { type, text }
  const [directoryBusy, setDirectoryBusy] = useState(false);
  const [directoryTip, setDirectoryTip] = useState(null); // { type: "error"|"success"|"info", text }
  const [directoryModal, setDirectoryModal] = useState(null); // { kind, directory }
  const [directoryModalTip, setDirectoryModalTip] = useState(null); // { type, text }
  const [selectedUploadFile, setSelectedUploadFile] = useState(null);
  const [uploadDragOver, setUploadDragOver] = useState(false);
  const [modalPreviewInfo, setModalPreviewInfo] = useState(null);
  // modalPreviewInfo: { directoryId, directoryName, documentId, fileName, segments, fullSegments?, chunks, fullChunks?, chunkTotal? }
  const [segmentDetailModal, setSegmentDetailModal] = useState(null); // { title, content }
  const [chunkConfigModal, setChunkConfigModal] = useState(null); // { directoryId, directoryName, documentId, fileName }
  const [chunkConfigForm, setChunkConfigForm] = useState(defaultChunkForm);
  const [chunkPreviewBusy, setChunkPreviewBusy] = useState(false);
  const [chunkPreviewList, setChunkPreviewList] = useState([]);
  const [chunkPreviewTotal, setChunkPreviewTotal] = useState(0);
  const parentChildPreviewGroups = chunkConfigForm.chunkingMode === "PARENT_CHILD"
    ? groupParentChildPreviews(chunkPreviewList)
    : [];
  const parentPreviewCount = parentChildPreviewGroups.filter((group) => group.parent).length;
  const childPreviewCount = parentChildPreviewGroups.reduce((sum, group) => sum + (Array.isArray(group.children) ? group.children.length : 0), 0);
  const knowledgePreviewChunkGroups = Array.isArray(modalPreviewInfo?.chunks)
    ? groupParentChildPreviews(modalPreviewInfo.chunks)
    : [];
  const knowledgePreviewFullChunkGroups = Array.isArray(modalPreviewInfo?.fullChunks)
    ? groupParentChildPreviews(modalPreviewInfo.fullChunks)
    : knowledgePreviewChunkGroups;
  const knowledgePreviewHasParentChildChunks = Array.isArray(modalPreviewInfo?.chunks)
    && modalPreviewInfo.chunks.some((item) => item?.role === "parent" || item?.role === "child");
  const knowledgePreviewParentCount = knowledgePreviewChunkGroups.filter((group) => group.parent).length;
  const knowledgePreviewChildCount = knowledgePreviewChunkGroups.reduce((sum, group) => sum + (Array.isArray(group.children) ? group.children.length : 0), 0);
  const renderParentChildPreviewGroups = (groups, fullGroups = groups, orphanClassName = "segment-block clickable preview-segment-card") => (
    groups.map((group, idx) => {
      const fullGroup = fullGroups[idx] || group;
      return (
        <div key={group.parent?.parentRef || group.key || `pcg-${idx}`} className="parent-child-preview-group">
          {group.parent ? (
            <>
              <div
                className="parent-preview-card clickable"
                onClick={() => setSegmentDetailModal({
                  title: `父片 ${idx + 1}`,
                  content: fullGroup.parent?.content || group.parent.content || ""
                })}
                role="button"
                tabIndex={0}
              >
                <div className="parent-preview-head">
                  <div className="parent-preview-title-row">
                    <span className="segment-badge parent">{`父片 ${idx + 1}`}</span>
                  </div>
                  <div className="parent-preview-meta">
                    <span>{(group.parent.content || "").length} 字</span>
                    <span>{countPreviewLines(group.parent.content)} 行</span>
                    <span>{group.children.length} 个子片</span>
                  </div>
                </div>
                <div className="segment-content segment-content-clamp parent">{group.parent.content}</div>
              </div>
              <div className="child-preview-panel">
                <div className="child-preview-panel-head">
                  <span className="child-preview-panel-title">子片清单</span>
                  <span className="child-preview-panel-count">{group.children.length} 条</span>
                </div>
                <div className="child-preview-list">
                  {group.children.map((child, childIdx) => {
                    const fullChild = fullGroup.children?.[childIdx] || child;
                    return (
                      <div
                        key={`${group.parent.parentRef || idx}-child-${childIdx}`}
                        className="child-preview-card clickable"
                        onClick={() => setSegmentDetailModal({
                          title: formatParentChildPreviewTitle(childIdx + 1),
                          content: fullChild.content || child.content || ""
                        })}
                        role="button"
                        tabIndex={0}
                      >
                        <div className="child-preview-head">
                          <div className="child-preview-title-row">
                            <span className="segment-badge child">{formatParentChildPreviewTitle(childIdx + 1)}</span>
                          </div>
                          <div className="child-preview-meta">
                            <span>{(child.content || "").length} 字</span>
                            <span>{countPreviewLines(child.content)} 行</span>
                          </div>
                        </div>
                        <div className="segment-content segment-content-clamp child">{child.content}</div>
                      </div>
                    );
                  })}
                </div>
              </div>
            </>
          ) : (
            group.children.map((item, orphanIdx) => {
              const fullChild = fullGroup.children?.[orphanIdx] || item;
              return (
                <div
                  key={`orphan-${idx}-${orphanIdx}`}
                  className={orphanClassName}
                  onClick={() => setSegmentDetailModal({
                    title: fullChild.title || item.title || `分片 ${orphanIdx + 1}`,
                    content: fullChild.content || item.content || ""
                  })}
                  role="button"
                  tabIndex={0}
                >
                  <div className="segment-number">{item.title || `分片 ${orphanIdx + 1}`}</div>
                  <div className="segment-content segment-content-clamp preview-segment-text">{item.content}</div>
                </div>
              );
            })
          )}
        </div>
      );
    })
  );
  const [publishCandidate, setPublishCandidate] = useState(null); // { directoryId, loading, documentId, fileName, error }
  const [msg, setMsg] = useState("");
  const [strategyForm, setStrategyForm] = useState(emptyStrategy);
  const [editingCode, setEditingCode] = useState("");
  const createKbQaSessionId = () => {
    try {
      return `KBQA-${crypto.randomUUID()}`;
    } catch {
      return `KBQA-${Date.now()}`;
    }
  };
  const [kbQaForm, setKbQaForm] = useState({
    knowledgeBaseId: "",
    sessionId: createKbQaSessionId(),
    userId: "admin-validator",
    question: ""
  });
  const [kbQaMessages, setKbQaMessages] = useState([]);
  const [kbQaBusy, setKbQaBusy] = useState(false);
  const [kbQaStatus, setKbQaStatus] = useState("选择知识库并输入问题，系统会按 SSE 流式返回问答结果。");
  const [kbQaSteps, setKbQaSteps] = useState([]);
  const [kbQaShowAllSources, setKbQaShowAllSources] = useState(false);
  const [kbQaSelectedMessageId, setKbQaSelectedMessageId] = useState("");
  const [kbQaHistoryExpanded, setKbQaHistoryExpanded] = useState(false);
  // On refresh: keep sidebar collapsed and do not jump to config pages.
  const [sidebarOpen, setSidebarOpen] = useState({ system: false, ops: false, dirs: false });

  const findDirectory = (directoryId) => directories.find((d) => d.id === directoryId) || null;
  const shorten = (text, max = 260) => {
    const s = String(text || "");
    if (s.length <= max) return s;
    return s.slice(0, max) + "...";
  };

  const normalizeChunkForm = (doc) => {
    const config = doc?.chunkConfig || {};
    const legacyChunkingModeMap = {
      FIXED: "SIZE",
      TOKEN: "SIZE",
      SENTENCE: "SENTENCE",
      PARAGRAPH: "RECURSIVE",
      RECURSIVE: "RECURSIVE",
      HEADING: "DOCUMENT_STRUCTURE",
      DELIMITER: "DELIMITER"
    };
    const normalizedChunkingMode = legacyChunkingModeMap[doc?.chunkingMode] || legacyChunkingModeMap[doc?.chunkRuleType] || doc?.chunkingMode || "SIZE";
    const normalizedFrontIndexType = doc?.frontIndexType || doc?.chunkRuleType || "SUMMARY";
    const normalizedFileRetrievalMode = doc?.fileRetrievalMode || recommendFileRetrievalMode(normalizedChunkingMode);
    return {
      ...defaultChunkForm,
      chunkingMode: normalizedChunkingMode,
      frontIndexType: normalizedFrontIndexType,
      fileRetrievalMode: normalizedFileRetrievalMode,
      sourceChunkSize:
        Number(config.sourceChunkSize) > 0
          ? Number(config.sourceChunkSize)
          : Number(config.summarySourceSize) > 0
            ? Number(config.summarySourceSize)
            : Number(config.chunkSize) > 0
              ? Number(config.chunkSize)
              : defaultChunkForm.sourceChunkSize,
      sourceChunkOverlap:
        Number(config.sourceChunkOverlap) >= 0
          ? Number(config.sourceChunkOverlap)
          : Number(config.summarySourceOverlap) >= 0
            ? Number(config.summarySourceOverlap)
            : Number(config.chunkOverlap) >= 0
              ? Number(config.chunkOverlap)
              : defaultChunkForm.sourceChunkOverlap,
      minChunkLength: Number(config.minChunkLength) > 0 ? Number(config.minChunkLength) : defaultChunkForm.minChunkLength,
      parentChunkSize: Number(config.parentChunkSize) > 0 ? Number(config.parentChunkSize) : defaultChunkForm.parentChunkSize,
      parentOverlap: Number(config.parentOverlap) >= 0 ? Number(config.parentOverlap) : defaultChunkForm.parentOverlap,
      childChunkSize: Number(config.childChunkSize) > 0 ? Number(config.childChunkSize) : defaultChunkForm.childChunkSize,
      childOverlap: Number(config.childOverlap) >= 0 ? Number(config.childOverlap) : defaultChunkForm.childOverlap,
      delimiter: typeof config.delimiter === "string" && config.delimiter ? config.delimiter : defaultChunkForm.delimiter,
      summarySentenceCount: Number(config.summarySentenceCount) > 0 ? Number(config.summarySentenceCount) : defaultChunkForm.summarySentenceCount,
      hypotheticalQuestionCount:
        Number(config.hypotheticalQuestionCount) > 0 ? Number(config.hypotheticalQuestionCount) : defaultChunkForm.hypotheticalQuestionCount,
      vectorRecallCount:
        Number(config.vectorRecallCount) > 0
          ? Number(config.vectorRecallCount)
          : Number(config.metadataKeywordCount) > 0
            ? Number(config.metadataKeywordCount)
            : defaultChunkForm.vectorRecallCount
    };
  };

  const buildChunkPreviewConfigPayload = (form) => {
    switch (form.chunkingMode) {
      case "PARENT_CHILD":
        return {
          parentChunkSize: Number(form.parentChunkSize),
          parentOverlap: Number(form.parentOverlap),
          childChunkSize: Number(form.childChunkSize),
          childOverlap: Number(form.childOverlap)
        };
      case "DELIMITER":
        return {
          delimiter: form.delimiter || "\\n",
          minChunkLength: Number(form.minChunkLength)
        };
      case "SENTENCE":
      case "SIZE":
      case "RECURSIVE":
      case "DOCUMENT_STRUCTURE":
      default:
        return {
          sourceChunkSize: Number(form.sourceChunkSize),
          sourceChunkOverlap: Number(form.sourceChunkOverlap),
          minChunkLength: Number(form.minChunkLength)
        };
    }
  };

  const buildChunkConfigPayload = (form) => {
    const payload = {
      ...buildChunkPreviewConfigPayload(form)
    };
    switch (form.frontIndexType) {
      case "SUMMARY":
        payload.summarySentenceCount = Number(form.summarySentenceCount);
        break;
      case "HYPOTHETICAL_QUESTION":
        payload.hypotheticalQuestionCount = Number(form.hypotheticalQuestionCount);
        break;
      case "METADATA":
        payload.vectorRecallCount = Number(form.vectorRecallCount);
        break;
      default:
        break;
    }
    return payload;
  };

  const loadAll = async () => {
    setDirectoryBusy(true);
    try {
      const [dirRes, wordRes, stgRes, tRes, pRes] = await Promise.all([
        fetch(`${KB_API}/directories`),
        fetch(`${KB_API}/hotwords`),
        fetch(`${KB_API}/retrieval-strategies`),
        fetch(HUMAN_API),
        fetch(`${KB_API}/publish-tasks`)
      ]);

      const parseJsonOrThrow = async (res) => {
        if (!res.ok) {
          let msg = `HTTP ${res.status}`;
          try {
            const data = await res.clone().json();
            msg = data?.message || msg;
          } catch {
            try {
              const text = await res.clone().text();
              if (text && text.trim()) msg = text.trim();
            } catch {
              // ignore
            }
          }
          throw new Error(msg);
        }
        return await res.json();
      };

      const [dirs, words, stgs, ts, ps] = await Promise.all([
        parseJsonOrThrow(dirRes),
        parseJsonOrThrow(wordRes),
        parseJsonOrThrow(stgRes),
        parseJsonOrThrow(tRes),
        parseJsonOrThrow(pRes)
      ]);

      setDirectories(Array.isArray(dirs) ? dirs : []);
      setHotwords(Array.isArray(words) ? words : []);
      setStrategies(Array.isArray(stgs) ? stgs : []);
      setTickets(Array.isArray(ts) ? ts : []);
      setPublishTasks(Array.isArray(ps) ? ps : []);
      if (Array.isArray(dirs) && dirs.length) {
        setKbQaForm((v) => (
          v.knowledgeBaseId
            ? v
            : { ...v, knowledgeBaseId: activeDirectoryId || dirs[0].id }
        ));
      }
    } catch (e) {
      setDirectoryTip({ type: "error", text: `加载失败：${e?.message || "network error"}（请确认 system-server 7771 已启动）` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  useEffect(() => {
    void loadAll();
  }, []);

  const loadDocuments = async (directoryId) => {
    if (!directoryId) return;
    setDocsBusy(true);
    setDocsTip(null);
    try {
      const res = await fetch(`${KB_API}/directories/${directoryId}/documents`);
      if (!res.ok) throw new Error(await readErrorMessage(res));
      const data = await res.json();
      setActiveDirectoryDocs(Array.isArray(data) ? data : []);
    } catch (e) {
      setDocsTip({ type: "error", text: `加载知识失败：${e?.message || "network error"}` });
      setActiveDirectoryDocs([]);
    } finally {
      setDocsBusy(false);
    }
  };

  const openDirectoryKnowledge = async (directory) => {
    setActiveDirectoryId(directory.id);
    setSelectedDirectory(directory);
    setSysSection("knowledge");
    setSidebarOpen((v) => ({ ...v, dirs: true }));
    await loadDocuments(directory.id);
  };

  const readErrorMessage = async (res) => {
    try {
      const data = await res.clone().json();
      return data?.message || `HTTP ${res.status}`;
    } catch {
      try {
        const text = await res.clone().text();
        if (text && text.trim()) return text.trim();
      } catch {
        // ignore
      }
      return `HTTP ${res.status}`;
    }
  };

  const createDirectory = async (nameRaw, descriptionRaw) => {
    const name = (nameRaw || "").trim();
    const description = (descriptionRaw || "").trim();
    if (!name) {
      throw new Error("请输入目录名称");
    }
    setDirectoryBusy(true);
    try {
      const res = await fetch(`${KB_API}/directories`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name, description: description || `${name}目录待补充说明` })
      });
      if (!res.ok) {
        throw new Error(`创建失败：${await readErrorMessage(res)}`);
      }
      let data = null;
      try {
        data = await res.json();
      } catch {
        // 后端如果返回空 body，这里保证 UI 至少能提示并刷新列表
        setDirectoryTip({ type: "info", text: "目录创建成功，但响应解析失败，已尝试刷新列表。" });
        await loadAll();
        return null;
      }
      setDirectories((v) => [...v, data]);
      setDirectoryTip({ type: "success", text: `目录已创建：${data.name}` });
      return data;
    } catch (e) {
      throw e;
    } finally {
      setDirectoryBusy(false);
    }
  };

  const viewDirectory = async (directory) => {
    setDirectoryBusy(true);
    try {
      const res = await fetch(`${KB_API}/directories/${directory.id}`);
      if (!res.ok) {
        setDirectoryTip({ type: "error", text: `查询失败：${await readErrorMessage(res)}` });
        return;
      }
      const data = await res.json();
      setSelectedDirectory(data);
    } catch (e) {
      setDirectoryTip({ type: "error", text: `查询失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const startEditDirectory = (directory) => {
    setEditingDirectory({ id: directory.id, name: directory.name || "", description: directory.description || "" });
  };

  const openCreateDirectoryModal = () => {
    setCreatingDirectory({ name: "", description: "" });
    setCreatingDirectoryError("");
    setDirectoryModalTip(null);
    setDirectoryModal({ kind: "createDirectory" });
  };

  const saveNewDirectory = async () => {
    if (!creatingDirectory) return;
    setCreatingDirectoryError("");
    try {
      const data = await createDirectory(creatingDirectory.name, creatingDirectory.description);
      if (data) {
        setDirectoryModal(null);
        setCreatingDirectory(null);
        setCreatingDirectoryError("");
      }
    } catch (e) {
      setCreatingDirectoryError(e?.message || "network error");
    }
  };

  const saveDirectory = async () => {
    if (!editingDirectory) return;
    const name = editingDirectory.name.trim();
    if (!name) {
      setDirectoryTip({ type: "error", text: "目录名称不能为空" });
      return;
    }
    setDirectoryBusy(true);
    try {
      const res = await fetch(`${KB_API}/directories/${editingDirectory.id}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name, description: editingDirectory.description })
      });
      if (!res.ok) {
        setDirectoryTip({ type: "error", text: `更新失败：${await readErrorMessage(res)}` });
        return;
      }
      const data = await res.json();
      setDirectories((v) => v.map((x) => (x.id === data.id ? data : x)));
      setSelectedDirectory((v) => (v && v.id === data.id ? data : v));
      setEditingDirectory(null);
      setDirectoryModal(null);
      setDirectoryTip({ type: "success", text: `目录已更新：${data.name}` });
    } catch (e) {
      setDirectoryTip({ type: "error", text: `更新失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const deleteDirectory = async (directory) => {
    setDirectoryBusy(true);
    try {
      const res = await fetch(`${KB_API}/directories/${directory.id}`, { method: "DELETE" });
      if (!res.ok) {
        setDirectoryModalTip({ type: "error", text: `删除失败：${await readErrorMessage(res)}` });
        return;
      }
      setDirectories((v) => v.filter((x) => x.id !== directory.id));
      setSelectedDirectory((v) => (v && v.id === directory.id ? null : v));
      setEditingDirectory((v) => (v && v.id === directory.id ? null : v));
      setDirectoryModal(null);
      setDirectoryModalTip(null);
      setDirectoryTip({ type: "success", text: `目录已删除：${directory.name}` });
    } catch (e) {
      setDirectoryModalTip({ type: "error", text: `删除失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const openUploadModal = (directory) => {
    setSelectedUploadFile(null);
    setUploadDragOver(false);
    setModalPreviewInfo(null);
    setSegmentDetailModal(null);
    setDirectoryModalTip(null);
    setDirectoryModal({ kind: "upload", directory });
  };

  const commitUploadFile = async (directory, file) => {
    if (!file) {
      throw new Error("请选择文件");
    }
    const fd = new FormData();
    fd.append("directoryId", directory.id);
    fd.append("file", file);
    const res = await fetch(`${KB_API}/documents/commit-upload`, { method: "POST", body: fd });
    if (!res.ok) {
      throw new Error(await readErrorMessage(res));
    }
    const data = await res.json();
    if (!data?.documentId) {
      throw new Error("上传成功但未返回 documentId");
    }
    setModalPreviewInfo({
      directoryId: directory.id,
      directoryName: directory.name,
      documentId: data.documentId,
      fileName: data.fileName,
      segments: (data.segments || []).map((s) => ({ ...s, content: shorten(s.content, 260) })),
      fullSegments: null,
      chunks: []
    });
    return data;
  };

  const loadFullSegments = async (documentId) => {
    if (!documentId) return;
    const res = await fetch(`${KB_API}/documents/${documentId}/segments`);
    if (!res.ok) throw new Error(await readErrorMessage(res));
    const data = await res.json();
    const segments = Array.isArray(data) ? data : [];
    setModalPreviewInfo((v) => {
      if (!v || v.documentId !== documentId) return v;
      return {
        ...v,
        fullSegments: segments,
        segments: segments.map((s) => ({ title: s.title || `分段 ${s.segNo}`, content: shorten(s.content, 260), segNo: s.segNo }))
      };
    });
  };

  const loadChunksForDoc = async (documentId) => {
    if (!documentId) return;
    const res = await fetch(`${KB_API}/documents/${documentId}/chunks`);
    if (!res.ok) throw new Error(await readErrorMessage(res));
    const data = await res.json();
    const chunks = Array.isArray(data) ? data : [];
    setModalPreviewInfo((v) => {
      if (!v || v.documentId !== documentId) return v;
      return {
        ...v,
        fullChunks: chunks,
        chunkTotal: chunks.length,
        chunks: chunks.map((c) => ({ ...c, content: shorten(c.content, 400) }))
      };
    });
  };

  const openKnowledgePreview = async (directory, doc) => {
    setDirectoryModalTip(null);
      setModalPreviewInfo({
        directoryId: directory.id,
        directoryName: directory.name,
        documentId: doc.documentId,
        fileName: doc.fileName,
        segments: [],
        fullSegments: null,
        chunks: [],
        fullChunks: [],
        chunkTotal: 0
      });
    setDirectoryModal({ kind: "knowledgePreview", directory, doc });
    setDirectoryBusy(true);
    try {
      await loadFullSegments(doc.documentId);
      await loadChunksForDoc(doc.documentId);
    } catch (e) {
      setDirectoryModalTip({ type: "error", text: `加载预览失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const onSelectUploadFile = async (directory, file) => {
    setSelectedUploadFile(file || null);
    setUploadDragOver(false);
    setModalPreviewInfo(null);
    setDirectoryModalTip(null);
    if (!file) return;
    // Requirement: until user explicitly saves/commits, do not persist anything.
    // `/documents/upload` is preview-only and must not write DB.
    setDirectoryBusy(true);
    try {
      const fd = new FormData();
      fd.append("directoryId", directory.id);
      fd.append("file", file);
      const res = await fetch(`${KB_API}/documents/upload`, { method: "POST", body: fd });
      if (!res.ok) {
        throw new Error(await readErrorMessage(res));
      }
      const data = await res.json();
      const segs = Array.isArray(data?.segments) ? data.segments : [];
      const fullSegments = segs.map((s, idx) => ({
        segNo: idx + 1,
        title: s?.title || `分段 ${idx + 1}`,
        content: s?.content || ""
      }));
      setModalPreviewInfo({
        directoryId: directory.id,
        directoryName: directory.name,
        documentId: null, // not saved yet
        fileName: data?.fileName || file.name,
        segments: fullSegments.map((s) => ({ title: s.title, content: shorten(s.content, 260), segNo: s.segNo })),
        fullSegments,
        chunks: []
      });
    } catch (e) {
      setDirectoryModalTip({ type: "error", text: `生成预览失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const commitCurrentUpload = async (directory) => {
    if (modalPreviewInfo?.documentId) return modalPreviewInfo.documentId;
    if (!selectedUploadFile) {
      setDirectoryModalTip({ type: "error", text: "请先选择文件" });
      return null;
    }
    setDirectoryBusy(true);
    try {
      const data = await commitUploadFile(directory, selectedUploadFile);
      await loadFullSegments(data.documentId);
      await loadAll(); // refresh left badge counts
      setDirectoryModalTip({ type: "success", text: "已沉淀入库，可继续开始分片" });
      return data.documentId;
    } catch (e) {
      setDirectoryModalTip({ type: "error", text: `保存失败：${e?.message || "network error"}` });
      return null;
    } finally {
      setDirectoryBusy(false);
    }
  };

  const saveCurrentUploadAndGoList = async (directory) => {
    const savedFileName = modalPreviewInfo?.fileName || selectedUploadFile?.name || "";
    const docId = await commitCurrentUpload(directory);
    if (!docId) return;

    // Close upload modal and jump back to knowledge list.
    setDirectoryModal(null);
    setSelectedUploadFile(null);
    setUploadDragOver(false);
    setSegmentDetailModal(null);
    setModalPreviewInfo(null);
    setDirectoryModalTip(null);

    setSysSection("knowledge");
    setActiveDirectoryId(directory.id);
    setSidebarOpen((v) => ({ ...v, dirs: true }));
    await loadDocuments(directory.id);
    setDocsTip({ type: "success", text: `已沉淀入库：${directory.name}${savedFileName ? " / " + savedFileName : ""}` });
  };

  const loadChunkPreview = async (documentId, form) => {
    if (!documentId) return null;
    const config = buildChunkPreviewConfigPayload(form);
    const payload = {
      documentId,
      chunkingMode: form.chunkingMode,
      frontIndexType: form.frontIndexType,
      fileRetrievalMode: form.fileRetrievalMode,
      config
    };
    setChunkPreviewBusy(true);
    try {
      const chunkRes = await fetch(`${KB_API}/documents/chunk-preview`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      });
      if (!chunkRes.ok) throw new Error(await readErrorMessage(chunkRes));
      const chunkData = await chunkRes.json();
      const previews = Array.isArray(chunkData?.previews) ? chunkData.previews : [];
      setChunkPreviewList(previews);
      setChunkPreviewTotal(Number(chunkData?.totalChunks) || previews.length || 0);
      return { payload, previews, totalChunks: Number(chunkData?.totalChunks) || previews.length || 0 };
    } catch (e) {
      setDirectoryModalTip({ type: "error", text: `分片预览失败：${e?.message || "network error"}` });
      return null;
    } finally {
      setChunkPreviewBusy(false);
    }
  };

  const startAssignChunks = async (directory) => {
    const docId = modalPreviewInfo?.documentId || (await commitCurrentUpload(directory));
    if (!docId) return;
    let form = { ...defaultChunkForm };
    try {
      const res = await fetch(`${KB_API}/documents/${docId}`);
      if (res.ok) {
        const doc = await res.json();
        form = normalizeChunkForm(doc);
      }
    } catch {
      // Keep default values when detail loading fails.
    }
    setChunkConfigForm(form);
    setChunkPreviewList([]);
    setChunkPreviewTotal(0);
    setDirectoryModalTip(null);
    setChunkConfigModal({
      directoryId: directory.id,
      directoryName: directory.name,
      documentId: docId,
      fileName: modalPreviewInfo?.fileName || selectedUploadFile?.name || ""
    });

  };

  useEffect(() => {
    if (!chunkConfigModal?.documentId) return;
    const timer = setTimeout(() => {
      void loadChunkPreview(chunkConfigModal.documentId, chunkConfigForm);
    }, 220);
    return () => clearTimeout(timer);
  }, [
    chunkConfigModal?.documentId,
    chunkConfigForm.chunkingMode,
    chunkConfigForm.sourceChunkSize,
    chunkConfigForm.sourceChunkOverlap,
    chunkConfigForm.minChunkLength,
    chunkConfigForm.parentChunkSize,
    chunkConfigForm.parentOverlap,
    chunkConfigForm.childChunkSize,
    chunkConfigForm.childOverlap,
    chunkConfigForm.summarySentenceCount,
    chunkConfigForm.hypotheticalQuestionCount,
    chunkConfigForm.vectorRecallCount
  ]);

  const runAssignChunks = async () => {
    if (!chunkConfigModal?.documentId) return;
    const savedDirectoryId = chunkConfigModal.directoryId;
    const savedDirectoryName = chunkConfigModal.directoryName;
    const savedFileName = chunkConfigModal.fileName;
    setDirectoryBusy(true);
    try {
      const previewResult = await loadChunkPreview(chunkConfigModal.documentId, chunkConfigForm);
      if (!previewResult) return;
      const { payload, previews, totalChunks } = previewResult;

      const saveRes = await fetch(`${KB_API}/documents/save`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          documentId: chunkConfigModal.documentId,
          directoryId: chunkConfigModal.directoryId,
          fileName: chunkConfigModal.fileName,
          chunkingMode: chunkConfigForm.chunkingMode,
          frontIndexType: chunkConfigForm.frontIndexType,
          fileRetrievalMode: chunkConfigForm.fileRetrievalMode,
          config: buildChunkConfigPayload(chunkConfigForm)
        })
      });
      if (!saveRes.ok) throw new Error(await readErrorMessage(saveRes));

      setModalPreviewInfo((v) => {
        if (!v || v.documentId !== chunkConfigModal.documentId) return v;
        return { ...v, chunkTotal: totalChunks, fullChunks: previews || [], chunks: (previews || []).map((x) => ({ ...x, content: shorten(x.content, 400) })) };
      });
      setDirectoryTip({ type: "success", text: "保存成功：分段/分片已落库" });
      setChunkConfigModal(null);
      setChunkPreviewList([]);
      setChunkPreviewTotal(0);
      await loadAll();
      if (activeDirectoryId) {
        await loadDocuments(activeDirectoryId);
      }

      // After save, jump to knowledge list and show the saved doc.
      setDirectoryModal(null);
      setSegmentDetailModal(null);
      setSelectedUploadFile(null);
      setModalPreviewInfo(null);
      setDirectoryModalTip(null);
      setSysSection("knowledge");
      setActiveDirectoryId(savedDirectoryId);
      setSidebarOpen((v) => ({ ...v, dirs: true }));
      await loadDocuments(savedDirectoryId);
      setDocsTip({ type: "success", text: `保存成功：${savedDirectoryName || "知识库"} / ${savedFileName || "文件"}（已加入知识列表）` });
    } catch (e) {
      setDirectoryModalTip({ type: "error", text: `保存分片方案失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const loadLatestSavedDoc = async (directory) => {
    setPublishCandidate({ directoryId: directory.id, loading: true, documentId: "", fileName: "", error: "" });
    try {
      const res = await fetch(`${KB_API}/directories/${directory.id}/documents/latest`);
      if (!res.ok) {
        setPublishCandidate({ directoryId: directory.id, loading: false, documentId: "", fileName: "", error: await readErrorMessage(res) });
        return;
      }
      const data = await res.json();
      setPublishCandidate({
        directoryId: directory.id,
        loading: false,
        documentId: data?.documentId || "",
        fileName: data?.fileName || "",
        error: ""
      });
    } catch (e) {
      setPublishCandidate({ directoryId: directory.id, loading: false, documentId: "", fileName: "", error: e?.message || "network error" });
    }
  };

  const publishDirectoryDoc = async (directory, documentId) => {
    if (!directory?.id) {
      setDirectoryTip({ type: "error", text: "发布失败：未找到当前知识库" });
      return;
    }
    if (!documentId) {
      setDirectoryTip({ type: "error", text: "发布失败：当前目录没有已保存的文档（请先上传并开始分片）" });
      return;
    }
    setDirectoryBusy(true);
    setDirectoryTip(null);
    try {
      let publishForm = { ...defaultChunkForm };
      const detailRes = await fetch(`${KB_API}/documents/${documentId}`);
      if (detailRes.ok) {
        publishForm = normalizeChunkForm(await detailRes.json());
      }
      const publishRes = await fetch(`${KB_API}/documents/publish`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          documentId,
          directoryId: directory.id,
          chunkingMode: publishForm.chunkingMode,
          frontIndexType: publishForm.frontIndexType,
          fileRetrievalMode: publishForm.fileRetrievalMode,
          config: buildChunkConfigPayload(publishForm)
        })
      });
      if (!publishRes.ok) {
        setDirectoryTip({ type: "error", text: `发布失败：${await readErrorMessage(publishRes)}` });
        return;
      }
      await loadAll();
      if (activeDirectoryId) {
        await loadDocuments(activeDirectoryId);
      }
      setDirectoryTip({ type: "success", text: `目录 ${directory.name} 已提交发布任务` });
    } catch (e) {
      setDirectoryTip({ type: "error", text: `发布失败：${e?.message || "network error"}` });
    } finally {
      setDirectoryBusy(false);
    }
  };

  const deleteDocument = async (doc) => {
    if (!doc?.documentId) return;
    setDocsBusy(true);
    setDocsTip(null);
    try {
      const res = await fetch(`${KB_API}/documents/${doc.documentId}`, { method: "DELETE" });
      if (!res.ok) throw new Error(await readErrorMessage(res));
      await loadDocuments(activeDirectoryId);
      await loadAll();
      setDocsTip({ type: "success", text: `已删除知识：${doc.fileName || doc.documentId}` });
    } catch (e) {
      setDocsTip({ type: "error", text: `删除失败：${e?.message || "network error"}` });
    } finally {
      setDocsBusy(false);
    }
  };

  const saveStrategy = async () => {
    const payload = {
      ...strategyForm,
      retrievalMode: strategyForm.retrievalMode,
      fileRetrievalMode: strategyForm.retrievalMode === "FILE_MANAGER" ? strategyForm.fileRetrievalMode : null,
      recallTopK: Number(strategyForm.recallTopK),
      candidateTopK: Number(strategyForm.candidateTopK),
      rerankTopN: Number(strategyForm.rerankTopN),
      similarityThreshold: Number(strategyForm.similarityThreshold),
      tags: strategyForm.tags.split(",").map((x) => x.trim()).filter(Boolean)
    };
    const isUpdate = Boolean(editingCode);
    const res = await fetch(
      isUpdate ? `${KB_API}/retrieval-strategies/${editingCode}` : `${KB_API}/retrieval-strategies`,
      {
        method: isUpdate ? "PUT" : "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload)
      }
    );
    const data = await res.json();
    setStrategies((v) => {
      if (!isUpdate) return [...v, data];
      return v.map((x) => (x.strategyCode === data.strategyCode ? data : x));
    });
    setEditingCode("");
    setStrategyForm(emptyStrategy);
  };

  const editStrategy = (s) => {
    setEditingCode(s.strategyCode);
    setStrategyForm({
      strategyCode: s.strategyCode,
      name: s.name,
      retrievalMode: s.retrievalMode || "HYBRID",
      fileRetrievalMode: s.fileRetrievalMode || "SEGMENT_LOCATE",
      scopeType: s.scopeType || "GLOBAL",
      scopeId: s.scopeId || "",
      recallTopK: s.recallTopK ?? 8,
      candidateTopK: s.candidateTopK ?? 30,
      rerankTopN: s.rerankTopN ?? 8,
      similarityThreshold: s.similarityThreshold ?? 0.62,
      enableQueryRewrite: !!s.enableQueryRewrite,
      enableMultiQuery: !!s.enableMultiQuery,
      enableRerank: !!s.enableRerank,
      enableCompress: !!s.enableCompress,
      description: s.description || "",
      tags: (s.tags || []).join(",")
    });
  };

  const removeStrategy = async (s) => {
    await fetch(`${KB_API}/retrieval-strategies/${s.strategyCode}`, { method: "DELETE" });
    setStrategies((v) => v.filter((x) => x.strategyCode !== s.strategyCode));
  };

  const updateTicket = async (ticket, action) => {
    const advisorName = ticket.advisorName || window.prompt("请输入顾问姓名", "李顾问");
    if (!advisorName) return;
    // 走网关代理接口：网关会同步更新会话状态，并通过 WS/SSE 通知用户侧。
    await fetch(`${GATEWAY_HUMAN_API}/${ticket.ticketId}/${action}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ advisorName })
    });
    await loadAll();
  };

  const createTicket = async () => {
    await fetch(HUMAN_API, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ sessionId: `session-${Date.now()}`, userId: "u-demo", question: "请人工顾问接入会话。" })
    });
    await loadAll();
  };

  const openKbQaWorkbench = (knowledgeBaseId = "") => {
    const nextKnowledgeBaseId = knowledgeBaseId || activeDirectoryId || kbQaForm.knowledgeBaseId || directories[0]?.id || "";
    setSysSection("kbqa");
    setSidebarOpen((v) => ({ ...v, ops: true }));
    setKbQaForm((v) => ({
      ...v,
      knowledgeBaseId: nextKnowledgeBaseId
    }));
    if (nextKnowledgeBaseId) {
      void loadKbQaConversation(nextKnowledgeBaseId);
    }
  };

  const loadKbQaConversation = async (knowledgeBaseId, preferredSessionId = "") => {
    const kbId = (knowledgeBaseId || "").trim();
    if (!kbId) {
      setKbQaMessages([]);
      setKbQaSelectedMessageId("");
      setKbQaStatus("请选择知识库。");
      return;
    }
    try {
      const sessionRes = await fetch(`${RAG_SESSION_API}?knowledgeBaseId=${encodeURIComponent(kbId)}`);
      if (!sessionRes.ok) {
        throw new Error(await readErrorMessage(sessionRes));
      }
      const sessions = await sessionRes.json();
      const targetSessionId = preferredSessionId || sessions?.[0]?.sessionId || "";
      if (!targetSessionId) {
        setKbQaMessages([]);
        setKbQaSelectedMessageId("");
        setKbQaForm((v) => ({ ...v, knowledgeBaseId: kbId, sessionId: createKbQaSessionId() }));
        setKbQaStatus("当前知识库暂无历史问答，可直接开始新问答。");
        setKbQaSteps([]);
        return;
      }
      const historyRes = await fetch(`${RAG_SESSION_API}/${encodeURIComponent(targetSessionId)}/messages`);
      if (!historyRes.ok) {
        throw new Error(await readErrorMessage(historyRes));
      }
      const history = await historyRes.json();
      const restoredMessages = Array.isArray(history?.messages)
        ? history.messages.map((item) => ({
          id: item.id || createKbQaMessageId("restored"),
          role: String(item.role || "").toLowerCase(),
          title: String(item.role || "").toUpperCase() === "USER" ? "问答问题" : "知识库回答",
          body: item.content || "",
          sources: Array.isArray(item.sources) ? item.sources : [],
          confidence: typeof item.confidence === "number" ? item.confidence : null,
          needHuman: !!item.needHuman,
          streaming: String(item.status || "").toUpperCase() === "STREAMING",
          question: item.question || ""
        }))
        : [];
      const lastAssistant = [...restoredMessages].reverse().find((item) => item.role === "assistant");
      setKbQaMessages(restoredMessages);
      setKbQaSelectedMessageId(lastAssistant?.id || "");
      setKbQaShowAllSources(false);
      setKbQaHistoryExpanded(false);
      setKbQaSteps([]);
      setKbQaForm((v) => ({
        ...v,
        knowledgeBaseId: kbId,
        sessionId: history?.session?.sessionId || targetSessionId
      }));
      setKbQaStatus(restoredMessages.length ? "已恢复最近会话记录。" : "当前知识库暂无历史问答，可直接开始新问答。");
    } catch (e) {
      setKbQaStatus(`加载历史问答失败：${e?.message || "network error"}`);
    }
  };

  const clearKbQaConversation = () => {
    setKbQaMessages([]);
    setKbQaStatus("会话已清空，可继续验证新的问题。");
    setKbQaSteps([]);
    setKbQaShowAllSources(false);
    setKbQaHistoryExpanded(false);
    setKbQaSelectedMessageId("");
  };

  const resetKbQaSession = () => {
    setKbQaForm((v) => ({ ...v, sessionId: createKbQaSessionId() }));
    setKbQaStatus("已生成新的验证会话。");
    setKbQaSteps([]);
    setKbQaShowAllSources(false);
    setKbQaHistoryExpanded(false);
    setKbQaSelectedMessageId("");
  };

  const appendKbQaStep = (message, type = "status") => {
    const text = (message || "").trim();
    if (!text) {
      return;
    }
    setKbQaSteps((steps) => {
      if (steps[steps.length - 1]?.message === text) {
        return steps;
      }
      return [...steps, {
        id: createKbQaStepId(),
        type,
        message: text,
        time: new Date().toLocaleTimeString("zh-CN", { hour12: false })
      }];
    });
  };

  const updateStreamingAssistant = (updater) => {
    setKbQaMessages((messages) => {
      const next = [...messages];
      for (let i = next.length - 1; i >= 0; i -= 1) {
        if (next[i]?.role === "assistant" && next[i]?.streaming) {
          next[i] = updater(next[i]);
          break;
        }
      }
      return next;
    });
  };

  const handleKbQaStreamEvent = (eventName, payload) => {
    const eventType = payload?.type || eventName || "message";
    if (eventType === "status" || eventType === "retrieved") {
      if (payload?.message) {
        setKbQaStatus(payload.message);
        appendKbQaStep(payload.message, eventType);
      }
      if (Array.isArray(payload?.sources) || typeof payload?.confidence === "number" || typeof payload?.needHuman === "boolean") {
        updateStreamingAssistant((item) => ({
          ...item,
          sources: Array.isArray(payload?.sources) ? payload.sources : item.sources,
          confidence: typeof payload?.confidence === "number" ? payload.confidence : item.confidence,
          needHuman: typeof payload?.needHuman === "boolean" ? payload.needHuman : item.needHuman
        }));
      }
      return;
    }
    if (eventType === "delta") {
      updateStreamingAssistant((item) => ({
        ...item,
        body: `${item.body || ""}${payload?.delta || ""}`
      }));
      return;
    }
    if (eventType === "complete") {
      updateStreamingAssistant((item) => ({
        ...item,
        body: payload?.answer || item.body,
        sources: Array.isArray(payload?.sources) ? payload.sources : item.sources,
        confidence: typeof payload?.confidence === "number" ? payload.confidence : item.confidence,
        needHuman: typeof payload?.needHuman === "boolean" ? payload.needHuman : item.needHuman,
        streaming: false
      }));
      setKbQaStatus(payload?.message || "问答完成。");
      appendKbQaStep(payload?.message || "问答完成。", "complete");
      return;
    }
    if (eventType === "error") {
      updateStreamingAssistant((item) => ({
        ...item,
        body: item.body || payload?.message || "流式问答失败。",
        streaming: false
      }));
      setKbQaStatus(payload?.message || "流式问答失败。");
      appendKbQaStep(payload?.message || "流式问答失败。", "error");
    }
  };

  const runKbQaValidation = async () => {
    const question = (kbQaForm.question || "").trim();
    const knowledgeBaseId = (kbQaForm.knowledgeBaseId || "").trim();
    if (!knowledgeBaseId) {
      setKbQaStatus("请选择知识库。");
      return;
    }
    if (!question) {
      setKbQaStatus("请输入要验证的问题。");
      return;
    }
    const sessionId = (kbQaForm.sessionId || "").trim() || createKbQaSessionId();
    const userId = (kbQaForm.userId || "").trim() || "admin-validator";
    const userMessageId = createKbQaMessageId("user");
    const assistantMessageId = createKbQaMessageId("assistant");
    setKbQaForm((v) => ({ ...v, sessionId }));
    setKbQaBusy(true);
    setKbQaStatus("正在发起知识库问答...");
    setKbQaSteps([{ id: createKbQaStepId(), type: "status", message: "正在发起知识库问答...", time: new Date().toLocaleTimeString("zh-CN", { hour12: false }) }]);
    setKbQaShowAllSources(false);
    setKbQaHistoryExpanded(false);
    setKbQaSelectedMessageId(assistantMessageId);
    setKbQaMessages((messages) => [
      ...messages,
      {
        id: userMessageId,
        role: "user",
        title: "问答问题",
        body: question
      },
      {
        id: assistantMessageId,
        role: "assistant",
        title: "知识库回答",
        body: "",
        sources: [],
        confidence: null,
        needHuman: false,
        streaming: true,
        question
      }
    ]);
    try {
      const res = await fetch(RAG_STREAM_API, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "text/event-stream"
        },
        body: JSON.stringify({
          question,
          sessionId,
          userId,
          knowledgeBaseId,
          traceId: `kbqa-${Date.now()}`
        })
      });
      if (!res.ok) {
        throw new Error(await readErrorMessage(res));
      }
      if (!res.body) {
        throw new Error("响应体为空，无法建立流式返回");
      }
      const reader = res.body.getReader();
      const decoder = new TextDecoder("utf-8");
      let buffer = "";
      const dispatchFrame = (frame) => {
        const lines = String(frame || "").replace(/\r/g, "").split("\n");
        let eventName = "message";
        const dataLines = [];
        lines.forEach((line) => {
          if (line.startsWith("event:")) {
            eventName = line.slice(6).trim();
            return;
          }
          if (line.startsWith("data:")) {
            dataLines.push(line.slice(5).trimStart());
          }
        });
        if (!dataLines.length) {
          return;
        }
        const raw = dataLines.join("\n");
        try {
          handleKbQaStreamEvent(eventName, JSON.parse(raw));
        } catch {
          handleKbQaStreamEvent(eventName, { type: eventName, message: raw, delta: raw });
        }
      };
      while (true) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        let boundary = buffer.indexOf("\n\n");
        while (boundary >= 0) {
          const frame = buffer.slice(0, boundary);
          buffer = buffer.slice(boundary + 2);
          dispatchFrame(frame);
          boundary = buffer.indexOf("\n\n");
        }
      }
      const tail = buffer.trim();
      if (tail) {
        dispatchFrame(tail);
      }
    } catch (e) {
      updateStreamingAssistant((item) => ({
        ...item,
        body: item.body || `验证失败：${e?.message || "network error"}`,
        streaming: false
      }));
      const errorMessage = `验证失败：${e?.message || "network error"}`;
      setKbQaStatus(errorMessage);
      appendKbQaStep(errorMessage, "error");
    } finally {
      setKbQaBusy(false);
    }
  };

  const handleKbQaQuestionKeyDown = (e) => {
    if (e.key !== "Enter") {
      return;
    }
    if (e.shiftKey) {
      return;
    }
    e.preventDefault();
    if (kbQaBusy) {
      return;
    }
    void runKbQaValidation();
  };

  const kbQaAssistantMessages = kbQaMessages.filter((item) => item.role === "assistant");
  const kbQaRounds = groupKbQaRounds(kbQaMessages);
  const kbQaCurrentRound = kbQaRounds[kbQaRounds.length - 1] || null;
  const kbQaHistoryRounds = kbQaRounds.slice(0, -1).reverse();
  const kbQaSelectedAssistant = kbQaAssistantMessages.find((item) => item.id === kbQaSelectedMessageId)
    || kbQaAssistantMessages[kbQaAssistantMessages.length - 1]
    || null;
  const kbQaVisibleSources = kbQaSelectedAssistant
    ? (kbQaShowAllSources ? (kbQaSelectedAssistant.sources || []) : (kbQaSelectedAssistant.sources || []).slice(0, 4))
    : [];
  const kbQaStepGroups = groupKbQaSteps(kbQaSteps);

  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>管理后台</h2>

        <div className="sidebar-group">
          <button className="sidebar-title-btn" type="button" onClick={() => setSidebarOpen((v) => ({ ...v, dirs: !v.dirs }))}>
            <span>知识库</span>
            <span className={`chev${sidebarOpen.dirs ? "" : " closed"}`}>▾</span>
          </button>
          <ul className={`sidebar-list dir-list${sidebarOpen.dirs ? "" : " collapsed"}`}>
            {directories.map((d) => (
              <li
                key={d.id}
                className={activeDirectoryId === d.id && sysSection === "knowledge" ? "selected" : ""}
                onClick={() => void openDirectoryKnowledge(d)}
                title={d.description || d.name}
              >
                <span className="dir-name">{d.name}</span>
                <span className="dir-badge">{Number(d.documentCount || 0)}</span>
              </li>
            ))}
          </ul>
        </div>

        <div className="sidebar-group">
          <button className="sidebar-title-btn" type="button" onClick={() => setSidebarOpen((v) => ({ ...v, ops: !v.ops }))}>
            <span>运营管理</span>
            <span className={`chev${sidebarOpen.ops ? "" : " closed"}`}>▾</span>
          </button>
          <ul className={`sidebar-list${sidebarOpen.ops ? "" : " collapsed"}`}>
          <li className={sysSection === "kbqa" ? "selected" : ""} onClick={() => openKbQaWorkbench()}>知识库问答</li>
            <li className={sysSection === "hotwords" ? "selected" : ""} onClick={() => setSysSection("hotwords")}>热词搜索</li>
            <li className={sysSection === "publish" ? "selected" : ""} onClick={() => setSysSection("publish")}>发布任务</li>
            <li className={sysSection === "advisor" ? "selected" : ""} onClick={() => setSysSection("advisor")}>人工顾问</li>
          </ul>
        </div>

        <div className="sidebar-group">
          <button className="sidebar-title-btn" type="button" onClick={() => setSidebarOpen((v) => ({ ...v, system: !v.system }))}>
            <span>系统管理</span>
            <span className={`chev${sidebarOpen.system ? "" : " closed"}`}>▾</span>
          </button>
          <ul className={`sidebar-list${sidebarOpen.system ? "" : " collapsed"}`}>
            <li className={sysSection === "directories" ? "selected" : ""} onClick={() => setSysSection("directories")}>知识库配置</li>
            <li className={sysSection === "config" ? "selected" : ""} onClick={() => setSysSection("config")}>检索策略</li>
          </ul>
        </div>
      </aside>
      <div className="right-content">
        {sysSection === "home" && (
          <div className="column">
            <h2>管理后台</h2>
            <div className="list-card">
              <strong>从这里开始</strong>
              <span>选择一个入口</span>
              <p>展开左侧「知识库」选择目录进入知识列表；或展开「系统管理」进入知识库配置。</p>
            </div>
          </div>
        )}

        {sysSection === "directories" && (
          <div className="column">
            <div className="section-header">
              <div><h2>知识库配置</h2><p>新增/编辑/删除目录（创建后会出现在左侧“知识库”列表）。</p></div>
              <div className="create-directory-wrap">
                <div className="create-directory">
                  <button onClick={openCreateDirectoryModal}>新建目录</button>
                  <button className="secondary" onClick={() => void loadAll()}>刷新</button>
                </div>
                {directoryTip && (
                  <div className={`inline-alert ${directoryTip.type}`} role={directoryTip.type === "error" ? "alert" : "status"}>
                    {directoryTip.text}
                  </div>
                )}
              </div>
            </div>

            <table className="data-table">
              <thead><tr><th>目录</th><th>文档数量</th><th>说明</th><th>操作</th></tr></thead>
              <tbody>
                {directories.map((item) => (
                  <tr key={item.id}>
                    <td>{item.name}</td>
                    <td>{item.documentCount}</td>
                    <td>{item.description}</td>
                    <td className="row-actions">
                      <button onClick={() => { setDirectoryModalTip(null); setDirectoryModal({ kind: "view", directory: item }); void viewDirectory(item); }}>查看</button>
                      <button onClick={() => { setDirectoryModalTip(null); startEditDirectory(item); setDirectoryModal({ kind: "edit", directory: item }); }}>编辑</button>
                      <button className="secondary" onClick={() => { setDirectoryModalTip(null); setDirectoryModal({ kind: "confirmDelete", directory: item }); }}>删除</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>

            {directoryModal?.kind === "view" && (
              <Modal title="目录详情" onClose={() => setDirectoryModal(null)}>
                {!selectedDirectory || selectedDirectory.id !== directoryModal.directory.id ? (
                  <div className="sn-modal-skeleton">加载中...</div>
                ) : (
                  <div className="sn-modal-kv">
                    <div><span className="sn-k">ID</span><span className="sn-v mono">{selectedDirectory.id}</span></div>
                    <div><span className="sn-k">名称</span><span className="sn-v">{selectedDirectory.name}</span></div>
                    <div><span className="sn-k">文档数量</span><span className="sn-v">{selectedDirectory.documentCount}</span></div>
                    <div><span className="sn-k">说明</span><span className="sn-v">{selectedDirectory.description || "-"}</span></div>
                  </div>
                )}
                <div className="sn-modal-footer">
                  <button className="secondary" onClick={() => setDirectoryModal(null)}>关闭</button>
                </div>
              </Modal>
            )}

            {directoryModal?.kind === "edit" && (
              <Modal title="编辑目录" onClose={() => { setDirectoryModal(null); setEditingDirectory(null); }}>
                {editingDirectory ? (
                  <>
                    <div className="sn-modal-kv">
                      <div><span className="sn-k">ID</span><span className="sn-v mono">{editingDirectory.id}</span></div>
                    </div>
                    <div className="form-group" style={{ marginTop: 10 }}>
                      <label>名称</label>
                      <input value={editingDirectory.name} onChange={(e) => setEditingDirectory({ ...editingDirectory, name: e.target.value })} />
                    </div>
                    <div className="form-group">
                      <label>说明</label>
                      <input value={editingDirectory.description} onChange={(e) => setEditingDirectory({ ...editingDirectory, description: e.target.value })} />
                    </div>
                    <div className="sn-modal-footer">
                      <button onClick={saveDirectory} disabled={directoryBusy}>保存</button>
                      <button className="secondary" onClick={() => { setDirectoryModal(null); setEditingDirectory(null); }} disabled={directoryBusy}>取消</button>
                    </div>
                  </>
                ) : (
                  <div className="sn-modal-skeleton">加载中...</div>
                )}
              </Modal>
            )}

            {directoryModal?.kind === "createDirectory" && (
              <Modal title="新建目录" onClose={() => { setDirectoryModal(null); setCreatingDirectory(null); setCreatingDirectoryError(""); }}>
                {creatingDirectory ? (
                  <>
                    <div className="form-group">
                      <label>名称</label>
                      <input
                        value={creatingDirectory.name}
                        onChange={(e) => { setCreatingDirectory({ ...creatingDirectory, name: e.target.value }); if (creatingDirectoryError) setCreatingDirectoryError(""); }}
                        aria-invalid={Boolean(creatingDirectoryError)}
                        placeholder="请输入目录名称"
                      />
                      {creatingDirectoryError && <div className="field-error" role="alert">{creatingDirectoryError}</div>}
                    </div>
                    <div className="form-group">
                      <label>说明</label>
                      <input
                        value={creatingDirectory.description}
                        onChange={(e) => setCreatingDirectory({ ...creatingDirectory, description: e.target.value })}
                        placeholder="可选：目录说明"
                      />
                    </div>
                    <div className="sn-modal-footer">
                      <button onClick={saveNewDirectory} disabled={directoryBusy}>创建</button>
                      <button className="secondary" onClick={() => { setDirectoryModal(null); setCreatingDirectory(null); setCreatingDirectoryError(""); }} disabled={directoryBusy}>取消</button>
                    </div>
                  </>
                ) : (
                  <div className="sn-modal-skeleton">加载中...</div>
                )}
              </Modal>
            )}

            {directoryModal?.kind === "confirmDelete" && (
              <Modal title="删除目录" onClose={() => { setDirectoryModal(null); setDirectoryModalTip(null); }}>
                <div className="sn-confirm-block danger">
                  <div className="sn-confirm-icon">!</div>
                  <div className="sn-confirm-title">确定删除这个目录？</div>
                  <div className="sn-confirm-target">{directoryModal.directory.name}</div>
                  <p className="sn-confirm-text">删除后将无法恢复。若后续仍需使用，需要重新创建目录。</p>
                </div>
                {directoryModalTip && (
                  <div className={`inline-alert ${directoryModalTip.type} modal-inline-alert`} role="alert">
                    {directoryModalTip.text}
                  </div>
                )}
                <div className="sn-modal-footer confirm">
                  <button className="danger" onClick={() => void deleteDirectory(directoryModal.directory)} disabled={directoryBusy}>确认删除</button>
                  <button className="secondary" onClick={() => { setDirectoryModal(null); setDirectoryModalTip(null); }} disabled={directoryBusy}>取消</button>
                </div>
              </Modal>
            )}

          </div>
        )}

        {sysSection === "knowledge" && (
          <div className="column">
            <div className="section-header">
              <div>
                <h2>知识列表</h2>
                <p>目录：{findDirectory(activeDirectoryId)?.name || activeDirectoryId || "-"}</p>
              </div>
              <div className="button-row">
                <button onClick={() => { const dir = findDirectory(activeDirectoryId); if (dir) openUploadModal(dir); }} disabled={!activeDirectoryId || docsBusy}>新增知识</button>
                    <button className="secondary" onClick={() => openKbQaWorkbench(activeDirectoryId)} disabled={!activeDirectoryId}>知识库问答</button>
                <button className="secondary" onClick={() => void loadDocuments(activeDirectoryId)} disabled={!activeDirectoryId || docsBusy}>刷新</button>
              </div>
            </div>

            {docsTip && (
              <div className={`inline-alert ${docsTip.type}`} role={docsTip.type === "error" ? "alert" : "status"}>
                {docsTip.text}
              </div>
            )}

            {docsBusy && <div className="sn-modal-skeleton">加载中...</div>}

            {!docsBusy && (
              <table className="data-table">
                <thead>
                  <tr>
                    <th>文件名</th>
                    <th>状态</th>
                    <th>更新时间</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  {activeDirectoryDocs.map((doc) => (
                    <tr key={doc.documentId}>
                      <td className="doc-file-cell" title={doc.fileName || doc.documentId}>{doc.fileName || doc.documentId}</td>
                      <td className="doc-status-cell">{formatDocumentStatus(doc.status)}</td>
                      <td className="doc-time-cell">{formatDateTime(doc.updatedAt)}</td>
                      <td className="row-actions">
                        <button onClick={() => { const dir = findDirectory(activeDirectoryId); if (dir) { void openKnowledgePreview(dir, doc); } }}>查看</button>
                        <button onClick={() => { const dir = findDirectory(activeDirectoryId); if (dir) { openUploadModal(dir); } }}>上传新版本</button>
                        <button onClick={() => { const dir = findDirectory(activeDirectoryId); if (dir) { setDirectoryModalTip(null); setModalPreviewInfo({ directoryId: dir.id, directoryName: dir.name, documentId: doc.documentId, fileName: doc.fileName, segments: [], chunks: [] }); void startAssignChunks(dir); } }} disabled={directoryBusy}>配置分片</button>
                        <button onClick={() => { const dir = findDirectory(activeDirectoryId); if (dir) { setDirectoryModalTip(null); setDirectoryModal({ kind: "confirmPublishDoc", directory: dir, doc }); } }}>发布</button>
                        <button className="secondary" onClick={() => void deleteDocument(doc)} disabled={docsBusy}>删除</button>
                      </td>
                    </tr>
                  ))}
                  {!activeDirectoryDocs.length && (
                    <tr><td colSpan={4} style={{ color: "#6b7280" }}>暂无知识，点击右上角“新增知识”上传文件。</td></tr>
                  )}
                </tbody>
              </table>
            )}

            {directoryModal?.kind === "upload" && (
              <Modal
                title={`上传知识 · ${directoryModal.directory.name}`}
                wide
                onClose={() => {
                  setDirectoryModal(null);
                  setSelectedUploadFile(null);
                  setUploadDragOver(false);
                  setModalPreviewInfo(null);
                  setSegmentDetailModal(null);
                  setDirectoryModalTip(null);
                }}
              >
                <div className="upload-panel">
                  <label
                    className={`upload-dropzone${uploadDragOver ? " dragover" : ""}`}
                    onDragOver={(e) => { e.preventDefault(); setUploadDragOver(true); }}
                    onDragLeave={() => setUploadDragOver(false)}
                    onDrop={(e) => {
                      e.preventDefault();
                      const file = e.dataTransfer?.files?.[0] || null;
                      void onSelectUploadFile(directoryModal.directory, file);
                    }}
                  >
                    <input
                      type="file"
                      className="upload-input"
                      onChange={(e) => void onSelectUploadFile(directoryModal.directory, e.target.files?.[0] || null)}
                    />
                    <span className="upload-dropzone-title">选择文件上传</span>
                    <span className="upload-dropzone-subtitle">
                      选择文件后将自动生成分段预览；点击“沉淀入库”保存到知识库；或点击“开始分片”自动保存并进入分片配置
                    </span>
                    <span className="upload-dropzone-file">
                      {selectedUploadFile ? selectedUploadFile.name : "未选择文件"}
                    </span>
                  </label>
                </div>

                {directoryModalTip && (
                  <div className={`inline-alert ${directoryModalTip.type} modal-inline-alert`} role="alert">
                    {directoryModalTip.text}
                  </div>
                )}

                {modalPreviewInfo && (
                  <div className="preview-block modal-preview-block">
                    <div className="section-title">分段预览</div>
                    <div className="preview-meta">
                      文件：{modalPreviewInfo.fileName || "-"} · 文档ID：{modalPreviewInfo.documentId || "-"}
                    </div>
                    <div className="preview-scroll">
                      <div className="segment-grid">
                        {modalPreviewInfo.segments.map((s, i) => (
                          <div
                            key={`s-${i}`}
                            className="segment-block clickable"
                            onClick={() => {
                              const segNo = s.segNo || (i + 1);
                              const full = modalPreviewInfo.fullSegments?.find((x) => Number(x.segNo) === Number(segNo));
                              if (full) {
                                setSegmentDetailModal({ title: full.title || `分段 ${segNo}`, content: full.content });
                              } else {
                                // Should rarely happen: segments are auto-loaded, but keep a safe fallback.
                                void loadFullSegments(modalPreviewInfo.documentId).then(() => {
                                  setModalPreviewInfo((v) => {
                                    const f = v?.fullSegments?.find((x) => Number(x.segNo) === Number(segNo));
                                    if (f) setSegmentDetailModal({ title: f.title || `分段 ${segNo}`, content: f.content });
                                    return v;
                                  });
                                });
                              }
                            }}
                            role="button"
                            tabIndex={0}
                          >
                            <div className="segment-number">{s.title || `分段 ${i + 1}`}</div>
                            <div className="segment-content">{s.content}</div>
                          </div>
                        ))}
                      </div>
                      {modalPreviewInfo.chunks?.length > 0 && (
                        <>
                          <div className="section-title" style={{ marginTop: 12 }}>分片预览</div>
                          <div className="segment-grid">
                            {modalPreviewInfo.chunks.map((s, i) => (
                              <div
                                key={`c-${i}`}
                                className="segment-block clickable"
                                onClick={() => {
                                  const full = modalPreviewInfo.fullChunks?.[i];
                                  setSegmentDetailModal({ title: full?.title || s.title || `分片 ${i + 1}`, content: full?.content || s.content || "" });
                                }}
                                role="button"
                                tabIndex={0}
                              >
                                <div className="segment-number">{s.title || `分片 ${i + 1}`}</div>
                                <div className="segment-content">{s.content}</div>
                              </div>
                            ))}
                          </div>
                        </>
                      )}
                    </div>
                  </div>
                )}

                <div className="sn-modal-footer">
                  <button onClick={() => void saveCurrentUploadAndGoList(directoryModal.directory)} disabled={directoryBusy || !selectedUploadFile || !!modalPreviewInfo?.documentId}>沉淀入库</button>
                  <button className="secondary" onClick={() => void startAssignChunks(directoryModal.directory)} disabled={directoryBusy || (!selectedUploadFile && !modalPreviewInfo)}>开始分片</button>
                  <button
                    className="secondary"
                    onClick={() => {
                      setDirectoryModal(null);
                      setSelectedUploadFile(null);
                      setModalPreviewInfo(null);
                      setSegmentDetailModal(null);
                      setDirectoryModalTip(null);
                    }}
                    disabled={directoryBusy}
                  >
                    关闭
                  </button>
                </div>
              </Modal>
            )}

            {directoryModal?.kind === "knowledgePreview" && (
              <Modal title={`查看知识 · ${directoryModal.doc?.fileName || directoryModal.doc?.documentId || ""}`} wide onClose={() => { setDirectoryModal(null); setDirectoryModalTip(null); setSegmentDetailModal(null); }}>
                {directoryModalTip && (
                  <div className={`inline-alert ${directoryModalTip.type} modal-inline-alert`} role="alert">
                    {directoryModalTip.text}
                  </div>
                )}
                {modalPreviewInfo && (
                  <div className="preview-block modal-preview-block">
                    <div className="knowledge-preview-head">
                      <div className="section-title">知识内容预览</div>
                      <div className="preview-meta">
                        文件：{modalPreviewInfo.fileName || "-"} · 文档ID：{modalPreviewInfo.documentId || "-"}
                      </div>
                    </div>
                    <div className="preview-scroll knowledge-preview-scroll">
                      <div className="knowledge-preview-section">
                        <div className="knowledge-preview-section-head">
                          <div className="section-title">分段预览</div>
                          <div className="preview-meta">共 {modalPreviewInfo.segments.length} 个分段</div>
                        </div>
                      <div className="segment-grid preview-segment-grid">
                        {modalPreviewInfo.segments.map((s, i) => (
                          <div
                            key={`vs-${i}`}
                            className="segment-block clickable preview-segment-card"
                            onClick={() => {
                              const segNo = s.segNo || (i + 1);
                              const full = modalPreviewInfo.fullSegments?.find((x) => Number(x.segNo) === Number(segNo));
                              if (full) setSegmentDetailModal({ title: full.title || `分段 ${segNo}`, content: full.content });
                            }}
                            role="button"
                            tabIndex={0}
                          >
                            <div className="segment-number">{s.title || `分段 ${i + 1}`}</div>
                            <div className="segment-content segment-content-clamp preview-segment-text">{s.content}</div>
                          </div>
                        ))}
                      </div>
                      </div>
                      {modalPreviewInfo.chunks?.length > 0 && (
                        <div className="knowledge-preview-section">
                          <div className="knowledge-preview-section-head">
                            <div className="section-title">分片预览</div>
                            <div className="preview-meta">
                              {knowledgePreviewHasParentChildChunks
                                ? `共 ${modalPreviewInfo.chunks.length} 条分片，父片 ${knowledgePreviewParentCount} 条，子片 ${knowledgePreviewChildCount} 条`
                                : `共 ${modalPreviewInfo.chunks.length} 条分片`}
                            </div>
                          </div>
                          {knowledgePreviewHasParentChildChunks ? (
                            <div className="chunk-preview-list">
                              {renderParentChildPreviewGroups(
                                knowledgePreviewChunkGroups,
                                knowledgePreviewFullChunkGroups,
                                "segment-block clickable preview-segment-card"
                              )}
                            </div>
                          ) : (
                            <div className="segment-grid preview-segment-grid">
                              {modalPreviewInfo.chunks.map((s, i) => (
                                <div
                                  key={`vc-${i}`}
                                  className="segment-block clickable preview-segment-card"
                                  onClick={() => {
                                    const full = modalPreviewInfo.fullChunks?.[i];
                                    setSegmentDetailModal({ title: full?.title || s.title || `分片 ${i + 1}`, content: full?.content || s.content || "" });
                                  }}
                                  role="button"
                                  tabIndex={0}
                                >
                                  <div className="segment-number">{s.title || `分片 ${i + 1}`}</div>
                                  <div className="segment-content segment-content-clamp preview-segment-text">{s.content}</div>
                                </div>
                              ))}
                            </div>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                )}
                <div className="sn-modal-footer">
                  <button onClick={() => { const dir = findDirectory(activeDirectoryId); if (dir) startAssignChunks(dir); }} disabled={directoryBusy || !modalPreviewInfo?.documentId}>配置分片</button>
                  <button className="secondary" onClick={() => setDirectoryModal(null)} disabled={directoryBusy}>关闭</button>
                </div>
              </Modal>
            )}

            {segmentDetailModal && (
              <Modal title={segmentDetailModal.title || "分段详情"} wide onClose={() => setSegmentDetailModal(null)} zIndex={2400}>
                <pre className="segment-full">{segmentDetailModal.content || ""}</pre>
                <div className="sn-modal-footer">
                  <button className="secondary" onClick={() => setSegmentDetailModal(null)}>关闭</button>
                </div>
              </Modal>
            )}

            {chunkConfigModal && (
              <Modal title="分片配置与预览" wide onClose={() => { setChunkConfigModal(null); setChunkPreviewList([]); setChunkPreviewTotal(0); }} zIndex={2300}>
                <div className="chunk-workbench">
                  <section className="chunk-workbench-panel chunk-workbench-config">
                    <div className="chunk-workbench-head">
                      <div className="section-title">分片规则</div>
                      <p>修改规则后，右侧预览会基于真实上传文件自动刷新。</p>
                    </div>
                    <div className="sn-modal-kv chunk-kv">
                      <div><span className="sn-k">所属知识库</span><span className="sn-v">{chunkConfigModal.directoryName}</span></div>
                      <div><span className="sn-k">文件名称</span><span className="sn-v">{chunkConfigModal.fileName}</span></div>
                      <div><span className="sn-k">文档ID</span><span className="sn-v mono">{chunkConfigModal.documentId}</span></div>
                    </div>
                    <div className="chunk-stat-strip">
                      <div className="chunk-stat-card accent">
                        <span className="chunk-stat-label">预览分片数</span>
                        <strong>{chunkPreviewList.length}</strong>
                      </div>
                      <div className="chunk-stat-card">
                        <span className="chunk-stat-label">总分片数</span>
                        <strong>{chunkPreviewTotal}</strong>
                      </div>
                    </div>
                    <div className="chunk-form-grid">
                      <div className="chunk-form-item">
                        <label>分片方式</label>
                        <select
                          value={chunkConfigForm.chunkingMode}
                          onChange={(e) =>
                            setChunkConfigForm({
                              ...chunkConfigForm,
                              chunkingMode: e.target.value,
                              fileRetrievalMode: recommendFileRetrievalMode(e.target.value)
                            })
                          }
                        >
                          {chunkingModeOptions.map((item) => (
                            <option key={item.value} value={item.value}>{item.label}</option>
                          ))}
                        </select>
                        <span className="chunk-form-help">
                          {(chunkingModeOptions.find((item) => item.value === chunkConfigForm.chunkingMode) || chunkingModeOptions[0]).desc}
                        </span>
                      </div>
                      <div className="chunk-form-item">
                        <label>前索引方式</label>
                        <select value={chunkConfigForm.frontIndexType} onChange={(e) => setChunkConfigForm({ ...chunkConfigForm, frontIndexType: e.target.value })}>
                          {frontIndexOptions.map((item) => (
                            <option key={item.value} value={item.value}>{item.label}</option>
                          ))}
                        </select>
                        <span className="chunk-form-help">
                          {(frontIndexOptions.find((item) => item.value === chunkConfigForm.frontIndexType) || frontIndexOptions[0]).desc}
                        </span>
                      </div>
                      <div className="chunk-form-item">
                        <label>文件管理检索</label>
                        <select value={chunkConfigForm.fileRetrievalMode} onChange={(e) => setChunkConfigForm({ ...chunkConfigForm, fileRetrievalMode: e.target.value })}>
                          {fileRetrievalModeOptions.map((item) => (
                            <option key={item.value} value={item.value}>{item.label}</option>
                          ))}
                        </select>
                        <span className="chunk-form-help">
                          {(fileRetrievalModeOptions.find((item) => item.value === chunkConfigForm.fileRetrievalMode) || fileRetrievalModeOptions[0]).desc}
                        </span>
                      </div>
                      {(chunkingFieldGroups[chunkConfigForm.chunkingMode] || []).map((field) => (
                        <div key={field.key} className="chunk-form-item">
                          <label>{field.label}</label>
                          <input
                            type={field.inputType || "number"}
                            value={chunkConfigForm[field.key]}
                            placeholder={field.placeholder || ""}
                            onChange={(e) => setChunkConfigForm({ ...chunkConfigForm, [field.key]: e.target.value })}
                          />
                          <span className="chunk-form-help">{field.help}</span>
                        </div>
                      ))}
                      {(frontIndexFieldGroups[chunkConfigForm.frontIndexType] || []).map((field) => (
                        <div key={field.key} className="chunk-form-item">
                          <label>{field.label}</label>
                          <input
                            type="number"
                            value={chunkConfigForm[field.key]}
                            onChange={(e) => setChunkConfigForm({ ...chunkConfigForm, [field.key]: e.target.value })}
                          />
                          <span className="chunk-form-help">{`${field.help} 该项不影响右侧分片预览，仅在后续前索引生成时生效。`}</span>
                        </div>
                      ))}
                      <div className="chunk-form-item chunk-form-note">
                        <label>配置说明</label>
                        <span className="chunk-form-help">
                          分片方式服务于文件管理和原文定位，前索引方式服务于向量召回入口，文件管理检索用于命中后回到段落、章节或父块上下文。当前页面已经把三者拆开保存。
                        </span>
                      </div>
                    </div>
                    {directoryModalTip && (
                      <div className={`inline-alert ${directoryModalTip.type} modal-inline-alert`} role="alert">
                        {directoryModalTip.text}
                      </div>
                    )}
                    <div className="sn-modal-footer chunk-footer">
                      <button onClick={() => void runAssignChunks()} disabled={directoryBusy || chunkPreviewBusy}>保存分片方案</button>
                      <button className="secondary" onClick={() => { setChunkConfigModal(null); setChunkPreviewList([]); setChunkPreviewTotal(0); }} disabled={directoryBusy}>关闭</button>
                    </div>
                  </section>
                  <section className="chunk-workbench-panel chunk-workbench-preview">
                    <div className="chunk-workbench-head">
                      <div className="section-title">分片预览</div>
              <p>{chunkPreviewBusy
                ? "正在根据完整文件重新生成分片..."
                : chunkConfigForm.chunkingMode === "PARENT_CHILD"
                  ? `当前预览共 ${chunkPreviewTotal} 条分片，父片 ${parentPreviewCount} 条，子片 ${childPreviewCount} 条`
                  : `当前预览共 ${chunkPreviewTotal} 条分片`}</p>
                    </div>
                    <div className="chunk-preview-scroll">
                      {chunkPreviewList.length ? (
                        <div className="chunk-preview-list">
                          {chunkConfigForm.chunkingMode === "PARENT_CHILD" ? (
                            renderParentChildPreviewGroups(parentChildPreviewGroups, parentChildPreviewGroups, "segment-block clickable preview-segment-card")
                          ) : (
                            chunkPreviewList.map((item, idx) => (
                              <div key={`cp-${idx}`} className="segment-block clickable preview-segment-card" onClick={() => setSegmentDetailModal({ title: item.title || `分片 ${idx + 1}`, content: item.content || "" })} role="button" tabIndex={0}>
                                <div className="segment-number">{item.title || `分片 ${idx + 1}`}</div>
                                <div className="segment-content segment-content-clamp preview-segment-text">{item.content}</div>
                              </div>
                            ))
                          )}
                        </div>
                      ) : (
                        <div className="sn-modal-skeleton">{chunkPreviewBusy ? "正在生成分片预览..." : "暂无分片预览"}</div>
                      )}
                    </div>
                  </section>
                </div>
              </Modal>
            )}

            {directoryModal?.kind === "confirmPublishDoc" && (
              <Modal title="发布知识" onClose={() => setDirectoryModal(null)}>
                <p>将发布知识「{directoryModal.doc?.fileName || directoryModal.doc?.documentId}」。</p>
                {directoryModalTip && (
                  <div className={`inline-alert ${directoryModalTip.type} modal-inline-alert`} role="alert">
                    {directoryModalTip.text}
                  </div>
                )}
                <div className="sn-modal-footer">
                  <button
                    onClick={() => {
                      const dir = directoryModal.directory;
                      const docId = directoryModal.doc?.documentId || "";
                      setDirectoryModal(null);
                      void publishDirectoryDoc(dir, docId);
                    }}
                    disabled={directoryBusy || !directoryModal.doc?.documentId}
                  >
                    提交发布
                  </button>
                  <button className="secondary" onClick={() => setDirectoryModal(null)} disabled={directoryBusy}>取消</button>
                </div>
              </Modal>
            )}
          </div>
        )}

        {sysSection === "kbqa" && (
          <div className="column">
            <div className="section-header">
              <div>
                <h2>知识库问答</h2>
                <p>直接使用智能客服同款 RAG 与大模型链路，验证知识库命中、回答质量和溯源效果。</p>
              </div>
              <div className="button-row">
                <button className="secondary" onClick={resetKbQaSession}>新会话</button>
                <button className="secondary" onClick={clearKbQaConversation}>清空记录</button>
              </div>
            </div>

            <div className="param-group kb-qa-toolbar">
              <div className="param-item">
                <label>知识库</label>
                <select
                  value={kbQaForm.knowledgeBaseId}
                  onChange={(e) => {
                    const nextKnowledgeBaseId = e.target.value;
                    setKbQaForm({ ...kbQaForm, knowledgeBaseId: nextKnowledgeBaseId });
                    if (!kbQaBusy) {
                      void loadKbQaConversation(nextKnowledgeBaseId);
                    }
                  }}
                >
                  <option value="">请选择知识库</option>
                  {directories.map((item) => (
                    <option key={item.id} value={item.id}>{item.name}</option>
                  ))}
                </select>
              </div>
              <div className="param-item">
                <label>sessionId</label>
                <input value={kbQaForm.sessionId} onChange={(e) => setKbQaForm({ ...kbQaForm, sessionId: e.target.value })} />
              </div>
              <div className="param-item">
                <label>userId</label>
                <input value={kbQaForm.userId} onChange={(e) => setKbQaForm({ ...kbQaForm, userId: e.target.value })} />
              </div>
            </div>

            <div className="kb-qa-layout">
              <section className="kb-qa-panel">
                <div className="list-card kb-qa-status-card">
                  <div className="kb-qa-status-head">
                    <div>
                      <strong>运行状态</strong>
                      <span>{kbQaBusy ? "流式输出中" : "待命"}</span>
                    </div>
                    <div className={`kb-qa-status-indicator${kbQaBusy ? " active" : ""}`}>{kbQaBusy ? "Streaming" : "Ready"}</div>
                  </div>
                  <p>{kbQaStatus}</p>
                  <div className="kb-qa-step-list">
                    {kbQaStepGroups.length ? kbQaStepGroups.map((group) => (
                      <div key={group.id} className={`kb-qa-step-group ${group.type || "status"}`}>
                        <div className={`kb-qa-step-item major ${group.type || "status"}`}>
                          <span className="kb-qa-step-dot" />
                          <div className="kb-qa-step-content">
                            <strong>{group.order ? `${group.order} ${group.title}` : group.title}</strong>
                            <span>{group.time}</span>
                          </div>
                        </div>
                        {group.children?.length ? (
                          <div className="kb-qa-substep-list">
                            {group.children.map((step) => (
                              <div key={step.id} className={`kb-qa-step-item sub ${step.type || "status"}`}>
                                <span className="kb-qa-step-dot" />
                                <div className="kb-qa-step-content">
                                  <strong>{step.message}</strong>
                                  <span>{step.time}</span>
                                </div>
                              </div>
                            ))}
                          </div>
                        ) : null}
                      </div>
                    )) : (
                      <div className="kb-qa-step-empty">当前没有运行步骤。</div>
                    )}
                  </div>
                </div>

                <div className="kb-qa-transcript">
                  {kbQaRounds.length ? (
                    <>
                      {kbQaCurrentRound ? (
                        <section className="kb-qa-current-round">
                          <div className="kb-qa-round-head">
                            <strong>当前问答</strong>
                            <span>{kbQaCurrentRound.assistant?.streaming ? "生成中" : "最新一轮"}</span>
                          </div>
                          {kbQaCurrentRound.user ? (
                            <article className="kb-qa-message user">
                              <div className="kb-qa-message-head">
                                <strong>{kbQaCurrentRound.user.title || "问答问题"}</strong>
                              </div>
                              <div className="kb-qa-message-body">{kbQaCurrentRound.user.body || "（空响应）"}</div>
                            </article>
                          ) : null}
                          {kbQaCurrentRound.assistant ? (
                            <article
                              className={`kb-qa-message assistant${kbQaSelectedAssistant?.id === kbQaCurrentRound.assistant.id ? " selected" : ""}`}
                              onClick={() => setKbQaSelectedMessageId(kbQaCurrentRound.assistant.id || "")}
                              role="button"
                              tabIndex={0}
                            >
                              <div className="kb-qa-message-head">
                                <strong>{kbQaCurrentRound.assistant.title || "知识库回答"}</strong>
                                {typeof kbQaCurrentRound.assistant.confidence === "number" ? (
                                  <span>{`置信度 ${(kbQaCurrentRound.assistant.confidence * 100).toFixed(0)}%`}</span>
                                ) : null}
                              </div>
                              <div className={`kb-qa-message-body kb-qa-rich-text${kbQaCurrentRound.assistant.streaming ? " streaming" : ""}`}>
                                {renderKbQaMessageBody(kbQaCurrentRound.assistant.body, kbQaCurrentRound.assistant.streaming)}
                              </div>
                              {Array.isArray(kbQaCurrentRound.assistant.sources) && kbQaCurrentRound.assistant.sources.length > 0 ? (
                                <div className="kb-qa-inline-sources">
                                  <span>{`命中 ${kbQaCurrentRound.assistant.sources.length} 条知识片段`}</span>
                                  {kbQaCurrentRound.assistant.needHuman ? <span>建议转人工复核</span> : null}
                                </div>
                              ) : null}
                            </article>
                          ) : null}
                        </section>
                      ) : null}

                      {kbQaHistoryRounds.length ? (
                        <section className="kb-qa-history">
                          <div className="kb-qa-round-head">
                            <strong>历史问答</strong>
                            <div className="kb-qa-history-head-actions">
                              <span>{`${kbQaHistoryRounds.length} 条`}</span>
                              <button
                                type="button"
                                className="kb-qa-history-toggle"
                                onClick={() => setKbQaHistoryExpanded((v) => !v)}
                              >
                                {kbQaHistoryExpanded ? "收起" : "展开"}
                              </button>
                            </div>
                          </div>
                          {kbQaHistoryExpanded ? (
                            <div className="kb-qa-history-list">
                              {kbQaHistoryRounds.map((round, idx) => (
                                <button
                                  key={round.id || `history-${idx}`}
                                  type="button"
                                  className={`kb-qa-history-item${kbQaSelectedAssistant?.id === round.assistant?.id ? " selected" : ""}`}
                                  onClick={() => setKbQaSelectedMessageId(round.assistant?.id || "")}
                                >
                                  <div className="kb-qa-history-top">
                                    <strong>{round.user?.body || "未记录问题"}</strong>
                                    <span>{round.assistant?.streaming ? "生成中" : `命中 ${(round.assistant?.sources || []).length} 条`}</span>
                                  </div>
                                  <p>{round.assistant?.body || "暂无回答内容"}</p>
                                </button>
                              ))}
                            </div>
                          ) : (
                            <div className="kb-qa-history-collapsed">
                              历史记录已收起。当前区域只保留本轮问答，避免旧答案干扰查看。
                            </div>
                          )}
                        </section>
                      ) : null}
                    </>
                  ) : (
                    <div className="kb-qa-empty">选择知识库并输入问题后，这里会显示流式回答和命中溯源。</div>
                  )}
                </div>

                <div className="kb-qa-composer">
                    <label>问答问题</label>
                  <textarea
                    value={kbQaForm.question}
                    onChange={(e) => setKbQaForm({ ...kbQaForm, question: e.target.value })}
                    onKeyDown={handleKbQaQuestionKeyDown}
                    placeholder="例如：员工出差报销的发票要求是什么？"
                  />
                  <div className="button-row">
                      <button onClick={() => void runKbQaValidation()} disabled={kbQaBusy}>开始问答</button>
                  </div>
                </div>
              </section>

              <aside className="kb-qa-side">
                <div className="kb-qa-side-shell">
                  <div className="kb-qa-side-card kb-qa-side-card-primary kb-qa-side-overview">
                    <div className="kb-qa-side-head">
                      <span className="kb-qa-side-kicker">Knowledge Base QA</span>
                      <strong>{findDirectory(kbQaForm.knowledgeBaseId)?.name || kbQaForm.knowledgeBaseId || "未选择知识库"}</strong>
                    </div>
                    <p>{findDirectory(kbQaForm.knowledgeBaseId)?.description || "直接使用流式 RAG 链路进行知识库问答验证。"}</p>
                    <div className="kb-qa-side-metrics">
                      <div className="kb-qa-metric-card">
                        <span>回答数</span>
                        <strong>{kbQaAssistantMessages.length}</strong>
                      </div>
                      <div className="kb-qa-metric-card">
                        <span>当前会话</span>
                        <strong>{kbQaForm.sessionId || "-"}</strong>
                      </div>
                    </div>
                  </div>
                  <div className="kb-qa-side-card">
                    <div className="kb-qa-side-head">
                      <span className="kb-qa-side-kicker">Selection</span>
                      <strong>当前选中回答</strong>
                    </div>
                    {kbQaSelectedAssistant ? (
                      <>
                        <div className="kb-qa-side-badge">{kbQaSelectedAssistant.streaming ? "正在生成" : "已完成"}</div>
                        <p>{kbQaSelectedAssistant.question || "当前回答对应的问题未记录。"}</p>
                      </>
                    ) : (
                      <p>左侧点击任一回答后，这里会显示该条回答的命中溯源。</p>
                    )}
                  </div>
                  <section className="kb-qa-side-card kb-qa-trace-card">
                    <div className="kb-qa-side-head">
                      <span className="kb-qa-side-kicker">Trace</span>
                      <strong>命中溯源</strong>
                    </div>
                    {kbQaSelectedAssistant && Array.isArray(kbQaSelectedAssistant.sources) && kbQaSelectedAssistant.sources.length > 0 ? (
                      <>
                        <div className="kb-qa-trace-summary">
                          <span className="kb-qa-side-badge">{`命中 ${kbQaSelectedAssistant.sources.length} 条来源`}</span>
                          {kbQaSelectedAssistant.needHuman ? <span className="kb-qa-side-badge warn">建议人工复核</span> : null}
                          {kbQaSelectedAssistant.sources.length > 4 ? (
                            <button
                              type="button"
                              className="kb-qa-trace-toggle"
                              onClick={() => setKbQaShowAllSources((v) => !v)}
                            >
                              {kbQaShowAllSources ? "收起" : `查看全部 ${kbQaSelectedAssistant.sources.length} 条`}
                            </button>
                          ) : null}
                        </div>
                        <div className="kb-qa-source-list">
                          {kbQaVisibleSources.map((source, idx) => (
                            <article key={`${kbQaSelectedAssistant.id || "selected"}-src-${idx}`} className="kb-qa-source-card">
                              <div className="kb-qa-source-card-head">
                                <strong>{source.sourceName || "未命名知识片段"}</strong>
                                <span>{source.pageNo != null ? `页码 ${source.pageNo}` : (source.documentId || "-")}</span>
                              </div>
                              <p>{source.chunkText || "-"}</p>
                            </article>
                          ))}
                        </div>
                      </>
                    ) : (
                      <div className="kb-qa-trace-empty">
                        <span className="kb-qa-side-badge">
                          {kbQaSelectedAssistant?.streaming ? "正在检索" : "暂无命中"}
                        </span>
                        <p>
                          {kbQaSelectedAssistant?.streaming
                            ? "当前回答正在检索和生成，命中溯源会随结果实时刷新。"
                            : "当前选中回答没有返回命中溯源。"}
                        </p>
                      </div>
                    )}
                  </section>
                </div>
              </aside>
            </div>
          </div>
        )}

        {sysSection === "hotwords" && (
          <div className="column">
            <h2>热词搜索</h2>
            {hotwords.map((w) => <div key={w.keyword} className="list-card"><strong>{w.keyword}</strong><span>热度: {w.score}</span></div>)}
          </div>
        )}

        {sysSection === "config" && (
          <div className="column">
            <h2>检索策略配置</h2>
            <div className="param-group">
              <div className="param-item"><label>编码</label><input value={strategyForm.strategyCode} disabled={Boolean(editingCode)} onChange={(e) => setStrategyForm({ ...strategyForm, strategyCode: e.target.value })} /></div>
              <div className="param-item"><label>名称</label><input value={strategyForm.name} onChange={(e) => setStrategyForm({ ...strategyForm, name: e.target.value })} /></div>
              <div className="param-item"><label>检索方式</label><select value={strategyForm.retrievalMode} onChange={(e) => setStrategyForm({ ...strategyForm, retrievalMode: e.target.value })}>{retrievalModeOptions.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}</select></div>
              <div className="param-item"><label>文件检索</label><select value={strategyForm.fileRetrievalMode} disabled={strategyForm.retrievalMode !== "FILE_MANAGER"} onChange={(e) => setStrategyForm({ ...strategyForm, fileRetrievalMode: e.target.value })}>{fileRetrievalModeOptions.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}</select></div>
              <div className="param-item"><label>scopeType</label><select value={strategyForm.scopeType} onChange={(e) => setStrategyForm({ ...strategyForm, scopeType: e.target.value })}><option value="GLOBAL">GLOBAL</option><option value="KNOWLEDGE_BASE">KNOWLEDGE_BASE</option><option value="DIRECTORY">DIRECTORY</option></select></div>
              <div className="param-item"><label>scopeId</label><input value={strategyForm.scopeId} onChange={(e) => setStrategyForm({ ...strategyForm, scopeId: e.target.value })} /></div>
              <div className="param-item"><label>recallTopK</label><input type="number" value={strategyForm.recallTopK} onChange={(e) => setStrategyForm({ ...strategyForm, recallTopK: e.target.value })} /></div>
              <div className="param-item"><label>candidateTopK</label><input type="number" value={strategyForm.candidateTopK} onChange={(e) => setStrategyForm({ ...strategyForm, candidateTopK: e.target.value })} /></div>
              <div className="param-item"><label>rerankTopN</label><input type="number" value={strategyForm.rerankTopN} onChange={(e) => setStrategyForm({ ...strategyForm, rerankTopN: e.target.value })} /></div>
              <div className="param-item"><label>threshold</label><input type="number" step="0.01" min="0" max="1" value={strategyForm.similarityThreshold} onChange={(e) => setStrategyForm({ ...strategyForm, similarityThreshold: e.target.value })} /></div>
              <div className="param-item single"><label>tags</label><input value={strategyForm.tags} onChange={(e) => setStrategyForm({ ...strategyForm, tags: e.target.value })} /></div>
            </div>
            <div className="button-row" style={{ marginTop: 12 }}>
              <button onClick={saveStrategy}>{editingCode ? "更新策略" : "创建策略"}</button>
              <button className="secondary" onClick={() => { setEditingCode(""); setStrategyForm(emptyStrategy); }}>重置</button>
            </div>
            <table className="data-table" style={{ marginTop: 12 }}><thead><tr><th>编码</th><th>名称</th><th>检索方式</th><th>作用域</th><th>参数</th><th>操作</th></tr></thead><tbody>
              {strategies.map((s) => <tr key={s.strategyCode}><td>{s.strategyCode}</td><td>{s.name}</td><td>{retrievalModeOptions.find((item) => item.value === s.retrievalMode)?.label || s.retrievalMode || "-"}{s.retrievalMode === "FILE_MANAGER" ? ` / ${fileRetrievalModeOptions.find((item) => item.value === s.fileRetrievalMode)?.label || s.fileRetrievalMode || "-"}` : ""}</td><td>{s.scope}</td><td>K={s.recallTopK}/{s.candidateTopK} R={s.rerankTopN} T={s.similarityThreshold}</td><td className="row-actions"><button className="secondary" onClick={() => editStrategy(s)}>编辑</button><button className="secondary" onClick={() => removeStrategy(s)}>删除</button></td></tr>)}
            </tbody></table>
          </div>
        )}

        {sysSection === "advisor" && (
          <div className="column">
            <div className="section-header"><div><h2>人工顾问工作台</h2><p>待接入、处理中、已归档状态流转。</p></div><button onClick={createTicket}>新增工单</button></div>
            <table className="data-table"><thead><tr><th>工单号</th><th>会话</th><th>问题</th><th>状态</th><th>顾问</th><th>操作</th></tr></thead><tbody>
              {tickets.map((t) => <tr key={t.ticketId}><td>{t.ticketId}</td><td>{t.sessionId}</td><td>{t.question}</td><td>{t.status}</td><td>{t.advisorName || "-"}</td><td className="row-actions">{t.status === "WAITING_HUMAN" && <button onClick={() => updateTicket(t, "accept")}>接单</button>}{t.status === "IN_PROGRESS" && <button onClick={() => updateTicket(t, "close")}>结单</button>}{t.status === "CLOSED" && <button className="secondary" disabled>已归档</button>}</td></tr>)}
            </tbody></table>
          </div>
        )}

        {sysSection === "publish" && (
          <div className="column">
            <h2>发布任务</h2>
                  {publishTasks.map((task) => <div key={task.taskId} className="list-card"><strong>{task.documentName}</strong><span>{formatDocumentStatus(task.status)}</span><p>任务号: {task.taskId} / 版本: {task.version}</p></div>)}
          </div>
        )}
      </div>
    </div>
  );
}

const createChatSessionId = () => {
  try {
    return `S-${crypto.randomUUID()}`;
  } catch {
    return `S-${Date.now()}`;
  }
};

const normalizeChatPayload = (payload) => (
  payload && typeof payload === "object" && !Array.isArray(payload) ? payload : {}
);

const isChatWsOpen = (ws) => ws && ws.readyState === WebSocket.OPEN;

const findStreamingAssistantIndex = (messages) => {
  for (let i = messages.length - 1; i >= 0; i -= 1) {
    if (messages[i]?.role === "assistant" && messages[i]?.streaming) {
      return i;
    }
  }
  return -1;
};

const mergeStreamingChatMessage = (messages, msg, payload) => {
  const next = [...messages];
  const streamEvent = payload.streamEvent || "";
  const index = findStreamingAssistantIndex(next);
  const current = index >= 0 ? next[index] : {};
  const baseUpdate = {
    intent: msg.intent || "GENERAL_QA",
    answerMode: msg.answerMode || current.answerMode || "",
    confidence: typeof msg.confidence === "number" ? msg.confidence : current.confidence,
    sources: Array.isArray(msg.sources) ? msg.sources : (current.sources || []),
    status: payload.status || current.status || ""
  };

  if (streamEvent === "start" || index < 0) {
    return [...next, {
      role: "assistant",
      title: "AI",
      body: streamEvent === "delta" ? (msg.content || "") : "",
      streaming: streamEvent !== "complete" && streamEvent !== "error",
      ...baseUpdate
    }];
  }

  if (streamEvent === "delta") {
    next[index] = {
      ...current,
      ...baseUpdate,
      body: `${current.body || ""}${msg.content || ""}`,
      streaming: true
    };
    return next;
  }

  next[index] = {
    ...current,
    ...baseUpdate,
    body: streamEvent === "retrieved" ? current.body : (msg.content || current.body || "（空响应）"),
    streaming: streamEvent === "retrieved"
  };
  return next;
};

const mergeFormRequest = (messages, msg, payload) => {
  const next = [...messages];
  for (let i = next.length - 1; i >= 0; i -= 1) {
    if (next[i]?.title === "AI" || next[i]?.role === "assistant") {
      next[i] = { ...next[i], payload };
      return next;
    }
  }
  return [...next, {
    role: msg.role || "SYSTEM",
    title: msg.title || "表单",
    body: msg.content,
    payload
  }];
};

const toDisplayMessage = (msg, payload) => ({
  role: msg.role || "SYSTEM",
  title: msg.title || "消息",
  body: msg.content,
  payload: Object.keys(payload).length ? payload : undefined
});

const mapChatHistoryMessages = (messages) => (
  Array.isArray(messages)
    ? messages.map((item) => {
        const role = String(item.role || "").toUpperCase();
        return {
          role: role === "USER" ? "USER" : "assistant",
          title: role === "USER" ? "用户" : (item.sender || "AI"),
          body: item.content || "",
          intent: item.intent || "",
          createdAt: item.createdAt || ""
        };
      })
    : []
);

const appendRestChatResponse = ({ data, setLastIntent, setLastSources, setPendingInteraction, setMessages }) => {
  const interaction = normalizeChatPayload(data.interaction);
  setLastIntent(data.intent || "");
  setLastSources(Array.isArray(data.sources) ? data.sources : []);
  setPendingInteraction(interaction);
  setMessages((items) => [...items, {
    role: "assistant",
    title: "AI",
    body: data.message || "（空响应）",
    payload: interaction
  }]);
};

function ChatView() {
  const [messages, setMessages] = useState([]);
  const [historyMessages, setHistoryMessages] = useState([]);
  const [historyExpanded, setHistoryExpanded] = useState(false);
  const [input, setInput] = useState("报账流程是什么？");
  const [sessionId, setSessionId] = useState(() => createChatSessionId());
  const [lastIntent, setLastIntent] = useState("");
  const [lastSources, setLastSources] = useState([]);
  const [forceHuman, setForceHuman] = useState(false);
  const [status, setStatus] = useState("");
  const [wsRole, setWsRole] = useState("USER"); // USER=用户侧，ADVISOR=顾问侧
  const [advisorName, setAdvisorName] = useState("李顾问");
  const [ws, setWs] = useState(null);
  const [pendingInteraction, setPendingInteraction] = useState({});
  const [manualAmount, setManualAmount] = useState("128.00");
  const [uploadInfo, setUploadInfo] = useState("通讯费电子发票-中国移动-2026年05月-128.00元");
  const [chatDirectories, setChatDirectories] = useState([]);
  const [chatKnowledgeBaseId, setChatKnowledgeBaseId] = useState("");

  const appendServerMessage = (msg) => {
    const payload = normalizeChatPayload(msg.payload);
    const hasPayload = Object.keys(payload).length > 0;
    const streamEvent = payload.streamEvent || "";
    if (msg.type === "CHAT" && msg.title === "AI" && streamEvent) {
      if (msg.intent) setLastIntent(msg.intent);
      if (Array.isArray(msg.sources)) setLastSources(msg.sources);
      setMessages((items) => mergeStreamingChatMessage(items, msg, payload));
      return;
    }
    if (hasPayload) {
      setPendingInteraction(payload);
    }
    if (msg.type === "FORM_REQUEST") {
      setMessages((items) => mergeFormRequest(items, msg, payload));
      return;
    }
    setMessages((items) => [...items, toDisplayMessage(msg, payload)]);
  };

  useEffect(() => {
    // 前端优先走 WebSocket：体验更像“实时聊天”，也能演示“转人工桥接”的实时对话。
    // wsRole=USER：用户消息可能走 Agent，也可能走桥接（转人工后）
    // wsRole=ADVISOR：顾问消息只走桥接转发，不走 Agent
    const qp = new URLSearchParams({
      conversationId: sessionId,
      role: wsRole,
      userId: "u-001",
      advisorName: wsRole === "ADVISOR" ? advisorName : ""
    });
    const socket = new WebSocket(`ws://localhost:7772/ws/chat?${qp.toString()}`);
    socket.onopen = () => setStatus("WebSocket connected");
    socket.onclose = () => setStatus("WebSocket closed");
    socket.onerror = () => setStatus("WebSocket error");
    socket.onmessage = (evt) => {
      try {
        const msg = JSON.parse(evt.data);
        if (msg.type === "CHAT") {
          if (msg.intent) setLastIntent(msg.intent);
          if (Array.isArray(msg.sources)) setLastSources(msg.sources);
          appendServerMessage(msg);
        } else if (msg.type === "FORM_REQUEST") {
          appendServerMessage(msg);
        } else if (msg.type === "SYSTEM") {
          setStatus(msg.content || "system");
        } else if (msg.type === "ERROR") {
          setStatus(msg.content || "error");
        }
      } catch {
        // ignore
      }
    };
    setWs(socket);
    return () => {
      try {
        socket.close();
      } catch {
        // ignore
      }
    };
  }, [sessionId, wsRole, advisorName]);

  useEffect(() => {
    let cancelled = false;
    const loadChatDirectories = async () => {
      try {
        const res = await fetch(`${KB_API}/directories`);
        if (!res.ok) {
          throw new Error(`HTTP ${res.status}`);
        }
        const data = await res.json();
        const dirs = Array.isArray(data) ? data : [];
        if (cancelled) {
          return;
        }
        setChatDirectories(dirs);
        setChatKnowledgeBaseId((current) => current || dirs[0]?.id || "");
      } catch (e) {
        if (!cancelled) {
          setStatus(`知识库目录加载失败: ${e?.message || "unknown error"}`);
        }
      }
    };
    void loadChatDirectories();
    return () => {
      cancelled = true;
    };
  }, []);

  const startNewSession = () => {
    setSessionId(createChatSessionId());
    setMessages([]);
    setHistoryMessages([]);
    setHistoryExpanded(false);
    setLastIntent("");
    setLastSources([]);
    setStatus("已切换到新会话");
    setForceHuman(false);
    setPendingInteraction({});
  };

  const loadChatHistory = async () => {
    const id = (sessionId || "").trim();
    if (!id) {
      setStatus("请先输入会话ID");
      return;
    }
    try {
      const res = await fetch(`${CHAT_API}/sessions/${encodeURIComponent(id)}/messages`);
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}`);
      }
      const data = await res.json();
      const restored = mapChatHistoryMessages(data.messages);
      setHistoryMessages(restored);
      setHistoryExpanded(false);
      const lastIntentMessage = [...restored].reverse().find((item) => item.intent);
      setLastIntent(lastIntentMessage?.intent || "");
      setPendingInteraction({});
      setStatus(restored.length ? `已加载 ${restored.length} 条历史消息，默认收起。` : "当前会话暂无历史消息");
    } catch (e) {
      setStatus(`恢复历史失败: ${e?.message || "unknown error"}`);
    }
  };

  const sendMessage = async () => {
    const text = input.trim();
    if (!text) return;
    setStatus("");
    setInput("");

    try {
      if (isChatWsOpen(ws)) {
        // WS 发送给后端：后端会路由到 Agent 或桥接给顾问，并把结果推回来。
        ws.send(JSON.stringify({
          type: "CHAT",
          conversationId: sessionId,
          role: wsRole,
          userId: "u-001",
          advisorName: wsRole === "ADVISOR" ? advisorName : undefined,
          knowledgeBaseId: chatKnowledgeBaseId || undefined,
          traceId: `t-${Date.now()}`,
          content: text,
          forceHuman: wsRole === "USER" ? forceHuman : false
        }));
      } else {
        // fallback：如果 WS 未连接，就用 REST `/api/chat/send` 保底联调。
        // 注意：顾问模式不支持 REST fallback（REST 是用户侧入口）。
        if (wsRole === "ADVISOR") {
          throw new Error("顾问模式需要 WebSocket 连接");
        }
        setMessages((v) => [
          ...v,
          { role: "USER", title: "用户", body: text }
        ]);
        const res = await fetch(`${CHAT_API}/send`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            conversationId: sessionId || null,
            userId: "u-001",
            knowledgeBaseId: chatKnowledgeBaseId || null,
            traceId: `t-${Date.now()}`,
            inputType: "text",
            content: text,
            forceHuman
          })
        });

        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        const data = await res.json();
        appendRestChatResponse({ data, setLastIntent, setLastSources, setPendingInteraction, setMessages });
      }
    } catch (e) {
      setStatus(`发送失败: ${e?.message || "unknown error"}`);
      setMessages((v) => [...v, { role: "assistant", title: "系统", body: "后端调用失败，请检查 chat-gateway-server 是否启动（7772）。" }]);
    }
  };

  const submitSlotValues = async (slotValues, label) => {
    if (!slotValues || !Object.keys(slotValues).length) {
      return;
    }
    setStatus("");
    setPendingInteraction({});
    setMessages((v) => [...v, {
      role: "USER",
      title: "用户",
      body: label || "已提交选择"
    }]);
    try {
      if (isChatWsOpen(ws)) {
        ws.send(JSON.stringify({
          type: "SLOT_SUBMIT",
          conversationId: sessionId,
          role: wsRole,
          userId: "u-001",
          knowledgeBaseId: chatKnowledgeBaseId || undefined,
          traceId: `t-${Date.now()}`,
          slotValues,
          forceHuman: false
        }));
        return;
      }
      if (wsRole === "ADVISOR") {
        throw new Error("顾问模式需要 WebSocket 连接");
      }
      const res = await fetch(`${CHAT_API}/send`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          conversationId: sessionId || null,
          userId: "u-001",
          knowledgeBaseId: chatKnowledgeBaseId || null,
          traceId: `t-${Date.now()}`,
          inputType: "form",
          content: "",
          slotValues,
          forceHuman: false
        })
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      appendRestChatResponse({ data, setLastIntent, setLastSources, setPendingInteraction, setMessages });
    } catch (e) {
      setStatus(`提交失败: ${e?.message || "unknown error"}`);
      setMessages((v) => [...v, { role: "assistant", title: "系统", body: "补参提交失败，请检查 chat-gateway-server 是否启动（7772）。" }]);
    }
  };

  const renderInteraction = (message) => {
    const payload = normalizeChatPayload(message?.payload);
    return renderInteractionPayload(payload);
  };

  const buildSingleSelectSlots = (payload, value, label) => {
    const field = payload.field;
    const slots = { [field]: value };
    if (field === "companyCode") {
      slots.companyName = label;
    } else if (field === "costCenter") {
      slots.costCenterName = label;
    } else if (field === "profitCenter") {
      slots.profitCenterName = label;
    }
    return slots;
  };

  const renderInteractionPayload = (payload) => {
    const options = Array.isArray(payload.options) ? payload.options : [];
    const title = payload.title || "请选择";
    if (payload.mode === "expense_type_cards" && Array.isArray(payload.cards)) {
      return (
        <div className="expense-type-grid">
          {payload.cards.map((card) => {
            const code = String(card.code || "");
            const title = String(card.title || code || "报账类型");
            return (
              <button
                key={code || title}
                type="button"
                className={`expense-type-card${card.highlight ? " highlighted" : ""}`}
                onClick={() => submitSlotValues(
                  { expenseType: code, expenseTypeName: title },
                  `选择报账类型：${title}`
                )}
              >
                <strong>{title}</strong>
                <span>{card.description || "进入对应报账流程"}</span>
                <small>
                  {card.requiresApplication ? "事前申请" : card.requiresImage ? "需要票据影像" : "无需影像"}
                  {card.requiresInvoiceAmount ? " · 自动识别金额" : ""}
                </small>
              </button>
            );
          })}
        </div>
      );
    }
    if (payload.mode === "single_select") {
      return (
        <div className="expense-option-list">
          {options.length ? options.map((option) => {
            const raw = option.raw && typeof option.raw === "object" ? option.raw : {};
            const value = String(option.value || "");
            const label = String(option.label || value || "选项");
            return (
              <button
                key={value || label}
                type="button"
                className="expense-option-card"
                onClick={() => submitSlotValues(buildSingleSelectSlots(payload, value, label), `${title}：${label}`)}
              >
                <strong>{label}</strong>
                <span>{value}</span>
                {(raw.owner || raw.companyCode || raw.amount || raw.period) && (
                  <small>
                    {[raw.owner, raw.companyCode, raw.period, raw.amount ? `${raw.amount} 元` : ""].filter(Boolean).join(" · ")}
                  </small>
                )}
              </button>
            );
          }) : (
            <div className="inline-alert warning">暂无可选数据，请确认 MCP 服务已启动并返回 mock 数据。</div>
          )}
        </div>
      );
    }
    if (payload.mode === "image_select_or_upload") {
      return (
        <div className="expense-upload-panel">
          <div className="expense-option-list">
            {options.map((option) => {
              const raw = option.raw && typeof option.raw === "object" ? option.raw : {};
              const value = String(option.value || "");
              const label = String(option.label || value || "影像");
              return (
                <button
                  key={value || label}
                  type="button"
                  className="expense-option-card"
                  onClick={() => submitSlotValues({ [payload.field]: value }, `选择影像：${label}`)}
                >
                  <strong>{label}</strong>
                  <span>{value}</span>
                  <small>{[raw.vendor, raw.invoiceNo, raw.amount ? `${raw.amount} 元` : ""].filter(Boolean).join(" · ")}</small>
                </button>
              );
            })}
          </div>
          <div className="expense-manual-row">
            <input value={uploadInfo} onChange={(e) => setUploadInfo(e.target.value)} />
            <button
              type="button"
              onClick={() => submitSlotValues({ [payload.uploadField || "imageInfo"]: uploadInfo }, "提交上传影像信息")}
            >
              提交影像
            </button>
          </div>
        </div>
      );
    }
    if (payload.mode === "amount_confirm") {
      return (
        <div className="expense-amount-panel">
          <strong>{payload.currency || "CNY"} {payload.amount}</strong>
          <div className="button-row">
            <button type="button" onClick={() => submitSlotValues({ [payload.field]: true }, `确认金额：${payload.amount}`)}>
              确认金额
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => submitSlotValues({ amount: manualAmount, [payload.field]: true }, `调整并确认金额：${manualAmount}`)}
            >
              按输入金额确认
            </button>
          </div>
          <input value={manualAmount} onChange={(e) => setManualAmount(e.target.value)} />
        </div>
      );
    }
    if (payload.mode === "amount_input") {
      return (
        <div className="expense-manual-row">
          <input value={manualAmount} onChange={(e) => setManualAmount(e.target.value)} />
          <button type="button" onClick={() => submitSlotValues({ [payload.field || "amount"]: manualAmount }, `输入金额：${manualAmount}`)}>
            提交金额
          </button>
        </div>
      );
    }
    return null;
  };

  const pendingInteractionPanel = renderInteractionPayload(normalizeChatPayload(pendingInteraction));

  const renderChatMessageBody = (message) => {
    if (message?.title === "AI" || message?.role === "assistant") {
      return (
        <div className={`kb-qa-message-body kb-qa-rich-text${message.streaming ? " streaming" : ""}`}>
          {renderKbQaMessageBody(message.body, message.streaming)}
        </div>
      );
    }
    return <span>{message?.body || ""}</span>;
  };

  const handleInputKeyDown = (e) => {
    if (e.key !== "Enter") {
      return;
    }
    if (e.shiftKey) {
      return;
    }
    e.preventDefault();
    void sendMessage();
  };

  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>意图识别</h2>
        <p>当前意图: {lastIntent || "-"}</p>
        <p>会话: {sessionId ? sessionId.slice(0, 12) + "..." : "-"}</p>
        <div className="form-group chat-kb-picker">
          <label>知识库 / 目录</label>
          <select
            value={chatKnowledgeBaseId}
            onChange={(e) => setChatKnowledgeBaseId(e.target.value)}
          >
            <option value="">不限定知识库</option>
            {chatDirectories.map((item) => (
              <option key={item.id} value={item.id}>{item.name || item.id}</option>
            ))}
          </select>
          <span>
            {chatKnowledgeBaseId
              ? (chatDirectories.find((item) => item.id === chatKnowledgeBaseId)?.description || "当前聊天会按该目录检索知识片段。")
              : "未选择时不会限定目录，可能导致知识库问题无法命中。"}
          </span>
        </div>
        <div className="form-group">
          <label>会话ID（同一会话用于桥接）</label>
          <input value={sessionId} onChange={(e) => setSessionId(e.target.value)} />
          <button className="secondary chat-session-reset" onClick={startNewSession}>新会话</button>
        </div>
        <div className="form-group">
          <label>连接身份</label>
          <div className="intent-buttons">
            <button className={wsRole === "USER" ? "active" : ""} onClick={() => setWsRole("USER")}>用户</button>
            <button className={wsRole === "ADVISOR" ? "active" : ""} onClick={() => setWsRole("ADVISOR")}>顾问</button>
          </div>
        </div>
        {wsRole === "ADVISOR" && (
          <div className="form-group">
            <label>顾问姓名</label>
            <input value={advisorName} onChange={(e) => setAdvisorName(e.target.value)} />
          </div>
        )}
        <div className="intent-buttons">
          <button className={!forceHuman ? "active" : ""} onClick={() => setForceHuman(false)}>自动识别</button>
          <button className={forceHuman ? "active" : ""} onClick={() => setForceHuman(true)}>转人工</button>
          <button onClick={() => { setForceHuman(false); setInput("帮我拉个讨论组讨论这件事"); }}>讨论组</button>
          <button onClick={() => { setForceHuman(false); setInput("我要报销差旅费，怎么走流程？"); }}>报账</button>
        </div>
        {status && <div className="status-text">{status}</div>}
      </aside>
      <div className="right-content">
        <div className="column">
          <div className="chat-column-head">
            <h2>消息区</h2>
            <button className="secondary" onClick={loadChatHistory}>恢复记录</button>
          </div>
          {historyMessages.length ? (
            <section className="chat-history-panel">
              <button
                type="button"
                className="chat-history-toggle"
                onClick={() => setHistoryExpanded((value) => !value)}
              >
                <strong>{`历史记录 ${historyMessages.length} 条`}</strong>
                <span>{historyExpanded ? "收起" : "展开查看"}</span>
              </button>
              {historyExpanded ? (
                <div className="chat-history-list">
                  {historyMessages.map((item, idx) => (
                    <article key={`${item.createdAt || "history"}-${idx}`} className="chat-history-item">
                      <strong>{item.title || (item.role === "USER" ? "用户" : "AI")}</strong>
                      <p>{item.body || "（空消息）"}</p>
                    </article>
                  ))}
                </div>
              ) : null}
            </section>
          ) : null}
          {messages.map((m, i) => (
            <div key={i} className={`message${m.streaming ? " streaming" : ""}`}>
              <div className="message-head">
                <strong>{m.title}:</strong>
                {m.streaming ? <span>生成中</span> : null}
                {!m.streaming && Array.isArray(m.sources) && m.sources.length ? <span>{`命中 ${m.sources.length} 条`}</span> : null}
              </div>
              {m.status && m.streaming ? <div className="message-status">{m.status}</div> : null}
              <div>{renderChatMessageBody(m)}</div>
            </div>
          ))}
          {pendingInteractionPanel && (
            <div className="pending-interaction-panel">
              <strong>{normalizeChatPayload(pendingInteraction).title || "请选择"}</strong>
              {pendingInteractionPanel}
            </div>
          )}
          <div className="input-area">
            <textarea
              className="chat-composer-input"
              value={input}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={handleInputKeyDown}
              rows={2}
            />
            <button onClick={sendMessage}>发送</button>
          </div>
        </div>
        <div className="column">
          <h2>溯源与热词</h2>
          <div className="list-card"><strong>溯源</strong><span>{lastSources.length ? `命中 ${lastSources.length} 条` : "暂无"}</span></div>
          {lastSources.slice(0, 3).map((s, idx) => (
            <div key={idx} className="list-card">
              <strong>{s.sourceName || "source"}</strong>
              <span>{s.pageNo != null ? `page ${s.pageNo}` : "-"}</span>
              <p>{s.chunkText || "-"}</p>
            </div>
          ))}
          <div className="list-card"><strong>讨论组建议</strong><span>MVP 阶段仅输出建议，不实际拉群。</span></div>
        </div>
      </div>
    </div>
  );
}

function ExpenseView() {
  const [step, setStep] = useState(1);
  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>步骤进度</h2>
        <div className="progress-track"><div className="progress-fill" style={{ width: `${((step + 1) / agentSteps.length) * 100}%` }} /></div>
        <ul>{agentSteps.map((item, i) => <li key={item} className={i <= step ? "selected" : ""}>{i + 1}. {item}</li>)}</ul>
      </aside>
      <div className="right-content">
        <div className="column">
          <h2>报账 Agent 执行台</h2>
          <div className="inline-alert info">
            Agent 通过 ReAct + MCP 工具调用，把自然语言报账诉求拆成资料校验、影像上传和单据生成等标准步骤。
          </div>
          <div className="form-group"><label>用户信息</label><input defaultValue="张三 / 解决方案事业部" /></div>
          <div className="form-group"><label>报销事由</label><input defaultValue="客户拜访差旅费" /></div>
          <div className="form-group"><label>上传发票</label><input type="file" /></div>
          <div className="button-row"><button className="secondary" onClick={() => setStep((v) => Math.max(0, v - 1))}>上一步</button><button onClick={() => setStep((v) => Math.min(agentSteps.length - 1, v + 1))}>下一步</button></div>
        </div>
        <div className="column">
          <h2>执行状态</h2>
          <div className="list-card"><strong>当前状态</strong><span>{agentSteps[step]}</span></div>
          <div className="list-card"><strong>报账单号</strong><span>#EXP-20260423-0019</span></div>
          <div className="list-card"><strong>工具轨迹</strong><span>{"queryUserProfile -> queryInvoiceAssets -> uploadImage -> createExpenseForm"}</span></div>
          <div className="list-card"><strong>价值说明</strong><span>把“知识获取”延伸到“业务执行”，是这个项目相对普通客服系统的核心区别。</span></div>
        </div>
      </div>
    </div>
  );
}

function Modal({ title, onClose, children, wide = false, zIndex }) {
  return (
    <div className="sn-modal-backdrop" onMouseDown={onClose} style={zIndex ? { zIndex } : undefined}>
      <div className={`sn-modal-dialog${wide ? " wide" : ""}`} onMouseDown={(e) => e.stopPropagation()}>
        <div className="sn-modal-header">
          <div className="sn-modal-title">{title}</div>
          <button className="sn-modal-close" onClick={onClose} aria-label="Close">×</button>
        </div>
        <div className="sn-modal-body">{children}</div>
      </div>
    </div>
  );
}

export default App;
