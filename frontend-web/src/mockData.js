export const documentDirectories = [
  {
    name: "制度手册",
    count: 12,
    description: "企业制度、员工手册、审批规范和组织管理文件。"
  },
  {
    name: "报账流程",
    count: 8,
    description: "差旅报销、日常费用报销、票据规范和财务审批说明。"
  },
  {
    name: "常见问题",
    count: 24,
    description: "覆盖日常咨询场景，用于高频问题沉淀与快速召回。"
  }
];

export const adminHotwords = [
  { name: "报账", score: 95 },
  { name: "审批", score: 87 },
  { name: "发票", score: 79 },
  { name: "制度", score: 68 },
  { name: "差旅", score: 62 }
];

export const retrievalStrategies = [
  {
    name: "混合检索",
    scope: "全局默认",
    description: "稠密召回 + 关键词召回组合，用于制度和 FAQ 混合场景。",
    tags: ["Dense", "Sparse", "Rerank"]
  },
  {
    name: "精准问答",
    scope: "常见问题",
    description: "面向高频标准问法，强调相似度阈值和召回速度。",
    tags: ["Threshold", "TopK", "FAQ"]
  },
  {
    name: "长文档增强",
    scope: "报账流程",
    description: "更适合制度长文档，结合父子分片和上下文压缩。",
    tags: ["ParentChild", "Compress", "LongDoc"]
  }
];

export const uploadChunks = {
  FILE_SEGMENTS: [
    "本文档介绍公司制度总览，涵盖组织架构、职责边界和例外审批流程。",
    "本段聚焦考勤管理和请假流程，包含打卡异常和补签说明。",
    "本段聚焦报账流程，强调票据校验、附件要求和审批链路。"
  ],
  TOKEN: [
    "固定 Token 分片适合快速接入，能稳定控制每片长度与重叠区间。",
    "该策略对 PDF 和长文档解析后的纯文本较友好，适合作为 MVP 默认值。",
    "后续可结合重排模型和元数据过滤提升召回稳定性。"
  ],
  SENTENCE: [
    "句子分片会优先保持语义边界，更适合 FAQ 和说明性文本。",
    "当文本由短句组成时，句子切分能减少语义截断。",
    "对复杂长段落的上下文保持略弱，通常建议配合父块补充。"
  ],
  PARAGRAPH: [
    "段落分片强调自然结构，适合规章制度、报告和说明文档。",
    "它保留了相对完整的叙事上下文，适合生成摘要和溯源引用。",
    "缺点是长度分布可能不均，需配合上限控制。"
  ],
  RECURSIVE: [
    "递归分片会按标题、段落、句号等层次逐步切分，兼顾完整性与长度约束。",
    "适合结构复杂的技术文档和混排文本。",
    "它通常是比固定长度更稳妥的升级策略。"
  ],
  HEADING: [
    "标题分片按章节层级组织文本，适合制度手册、流程说明、规范文档。",
    "每个分片保留标题语境，便于回答时展示来源。",
    "若原文标题不规范，需先做结构清洗。"
  ],
  PARENT_CHILD: [
    "父子分片会让检索命中子块，但返回时携带父块上下文。",
    "这个策略更适合报账流程、审批制度这类需要前后文理解的文档。",
    "它是当前方案中最适合长文档问答增强的一种设计。"
  ]
};

export const chatMessages = [
  {
    role: "user",
    title: "用户",
    body: "报账流程是什么？我需要先上传发票还是先填写事由？"
  },
  {
    role: "assistant",
    title: "AI Agent",
    body: "建议先确认报销事由和所属部门，再上传发票附件。参考《报账流程.pdf》第 2 段与《差旅制度.docx》第 4 段。"
  }
];

export const agentSteps = [
  "查询用户信息",
  "校验用户资料",
  "查询影像信息",
  "上传影像资料",
  "创建报账单"
];
