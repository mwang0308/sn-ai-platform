# frontend-web

前端是 `React 18 + Vite` 单页演示台，入口文件为 `src/App.jsx`，样式在 `src/styles.css`。当前没有路由 URL 分页，而是通过顶部 Tab 在一个页面内切换视图。

## 页面

- 项目总览：项目定位、架构和能力概览。
- 后台管理：知识目录、文档上传、分段/分片预览、分片配置、发布任务、热词、检索策略、人工工单。
- 聊天室：WebSocket 聊天、知识库/目录选择、RAG 流式输出、Markdown 回答、溯源、历史记录收起展示、转人工桥接、报账流程交互卡片。
- 报账 Agent：静态演示区，真实报账流程以聊天室中的交互为准。

## 后端依赖

前端代码中固定使用以下本地端口：

| 常量 | 地址 | 用途 |
| --- | --- | --- |
| `KB_API` | `http://localhost:7771/api/kb` | 知识库后台 |
| `HUMAN_API` | `http://localhost:7771/api/human/tickets` | system-server 人工工单 |
| `CHAT_API` | `http://localhost:7772/api/chat` | 聊天 REST 和历史记录 |
| `GATEWAY_HUMAN_API` | `http://localhost:7772/api/gateway/human/tickets` | 网关侧转人工操作 |
| `RAG_STREAM_API` | `http://localhost:7773/api/admin/rag/stream` | 后台知识库问答 SSE |
| `RAG_SESSION_API` | `http://localhost:7773/api/admin/rag/sessions` | RAG 问答历史 |
| WebSocket | `ws://localhost:7772/ws/chat` | 聊天室实时消息 |

## 启动

```bash
npm install
npm run dev
```

默认开发端口：`7776`。

## 构建

```bash
npm run build
```

## 聊天室说明

- 先在左侧选择“知识库 / 目录”，前端会把目录 ID 作为 `knowledgeBaseId` 传给后端。
- 普通知识问答通过 WebSocket 接收后端转发的 RAG delta 事件，并合并到同一条 AI 消息中。
- `Enter` 发送，`Shift + Enter` 换行。
- “恢复记录”只加载历史区，默认收起，不混入当前消息流。
- 报账流程中的公司、成本中心、利润中心、影像、金额确认等交互通过 `payload.mode` 渲染为卡片/选择控件。
