import { useEffect, useState } from "react";
import { agentSteps } from "./mockData";

const KB_API = "http://localhost:8081/api/kb";
const HUMAN_API = "http://localhost:8081/api/human/tickets";
const CHAT_API = "http://localhost:8082/api/chat";
const GATEWAY_HUMAN_API = "http://localhost:8082/api/gateway/human/tickets";

const adminSections = [
  { key: "directory", label: "目录管理" },
  { key: "hotwords", label: "热词搜索" },
  { key: "config", label: "检索策略" },
  { key: "advisor", label: "人工顾问" },
  { key: "publish", label: "发布任务" }
];

const viewTabs = [
  { key: "admin", label: "后台管理" },
  { key: "chat", label: "聊天室" },
  { key: "expense", label: "报账Agent" }
];

const emptyStrategy = {
  strategyCode: "",
  name: "",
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

function App() {
  const [activeView, setActiveView] = useState("admin");
  return (
    <div className="app">
      <header className="header">
        <div className="header-title">企业级智能客服与知识库系统</div>
        <div className="nav-buttons">
          {viewTabs.map((tab) => (
            <button key={tab.key} className={activeView === tab.key ? "active" : ""} onClick={() => setActiveView(tab.key)}>
              {tab.label}
            </button>
          ))}
        </div>
      </header>
      {activeView === "admin" && <AdminView />}
      {activeView === "chat" && <ChatView />}
      {activeView === "expense" && <ExpenseView />}
    </div>
  );
}

function AdminView() {
  const [section, setSection] = useState("directory");
  const [directories, setDirectories] = useState([]);
  const [hotwords, setHotwords] = useState([]);
  const [strategies, setStrategies] = useState([]);
  const [tickets, setTickets] = useState([]);
  const [publishTasks, setPublishTasks] = useState([]);
  const [previewInfo, setPreviewInfo] = useState(null);
  const [docDrafts, setDocDrafts] = useState({});
  const [newDirectoryName, setNewDirectoryName] = useState("");
  const [msg, setMsg] = useState("");
  const [strategyForm, setStrategyForm] = useState(emptyStrategy);
  const [editingCode, setEditingCode] = useState("");

  const loadAll = async () => {
    const [dirRes, wordRes, stgRes, tRes, pRes] = await Promise.all([
      fetch(`${KB_API}/directories`),
      fetch(`${KB_API}/hotwords`),
      fetch(`${KB_API}/retrieval-strategies`),
      fetch(HUMAN_API),
      fetch(`${KB_API}/publish-tasks`)
    ]);
    setDirectories(await dirRes.json());
    setHotwords(await wordRes.json());
    setStrategies(await stgRes.json());
    setTickets(await tRes.json());
    setPublishTasks(await pRes.json());
  };

  useEffect(() => {
    void loadAll();
  }, []);

  const createDirectory = async () => {
    const name = newDirectoryName.trim();
    if (!name) return;
    const res = await fetch(`${KB_API}/directories`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name, description: `${name}目录待补充说明` })
    });
    const data = await res.json();
    setDirectories((v) => [...v, data]);
    setNewDirectoryName("");
    setMsg(`目录已创建：${data.name}`);
  };

  const deleteDirectory = async (directory) => {
    if (!window.confirm(`确定删除目录「${directory.name}」吗？`)) return;
    await fetch(`${KB_API}/directories/${directory.id}`, { method: "DELETE" });
    setDirectories((v) => v.filter((x) => x.id !== directory.id));
  };

  const uploadPreview = async (directory) => {
    const uploadRes = await fetch(`${KB_API}/documents/upload-preview`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ directoryId: directory.id, fileName: `${directory.name}-示例文档.pdf` })
    });
    const uploadData = await uploadRes.json();
    const chunkRes = await fetch(`${KB_API}/documents/chunk-preview`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ documentId: uploadData.documentId, ruleType: "TOKEN", config: { tokenSize: 800, tokenOverlap: 200, minChunk: 100 } })
    });
    const chunkData = await chunkRes.json();
    await fetch(`${KB_API}/documents/save`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        documentId: uploadData.documentId,
        directoryId: directory.id,
        fileName: uploadData.fileName,
        ruleType: "TOKEN",
        config: { tokenSize: 800, tokenOverlap: 200, minChunk: 100 }
      })
    });
    setDocDrafts((v) => ({ ...v, [directory.id]: { documentId: uploadData.documentId, fileName: uploadData.fileName } }));
    setPreviewInfo({
      directoryName: directory.name,
      segments: uploadData.segments || [],
      chunks: chunkData.previews || []
    });
    setMsg(`已生成预览并暂存：${uploadData.fileName}`);
  };

  const publishDirectoryDoc = async (directory) => {
    let draft = docDrafts[directory.id];
    if (!draft) {
      await uploadPreview(directory);
      draft = docDrafts[directory.id];
    }
    const uploadRes = await fetch(`${KB_API}/documents/upload-preview`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ directoryId: directory.id, fileName: `${directory.name}-示例文档.pdf` })
    });
    const uploadData = await uploadRes.json();
    await fetch(`${KB_API}/documents/publish`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        documentId: uploadData.documentId,
        directoryId: directory.id,
        ruleType: "TOKEN",
        config: { tokenSize: 800, tokenOverlap: 200, minChunk: 100 }
      })
    });
    await loadAll();
    setMsg(`目录 ${directory.name} 已提交发布任务`);
  };

  const saveStrategy = async () => {
    const payload = {
      ...strategyForm,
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

  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>后台管理</h2>
        <ul>{adminSections.map((item) => <li key={item.key} className={section === item.key ? "selected" : ""} onClick={() => setSection(item.key)}>{item.label}</li>)}</ul>
      </aside>
      <div className="right-content">
        {section === "directory" && (
          <div className="column">
            <div className="section-header">
              <div><h2>目录管理</h2><p>创建目录并维护知识文档。</p></div>
              <div className="create-directory">
                <input value={newDirectoryName} onChange={(e) => setNewDirectoryName(e.target.value)} placeholder="输入目录名称" />
                <button onClick={createDirectory}>新建目录</button>
              </div>
            </div>
            <table className="data-table"><thead><tr><th>目录</th><th>文档数量</th><th>说明</th><th>操作</th></tr></thead><tbody>
              {directories.map((item) => <tr key={item.id}><td>{item.name}</td><td>{item.documentCount}</td><td>{item.description}</td><td className="row-actions"><button onClick={() => uploadPreview(item)}>上传预览</button><button onClick={() => publishDirectoryDoc(item)}>发布知识</button><button className="secondary" onClick={() => deleteDirectory(item)}>删除</button></td></tr>)}
            </tbody></table>
            {msg && <p className="status-text">{msg}</p>}
            {previewInfo && (
              <div className="preview-block">
                <div className="section-title">最近预览目录：{previewInfo.directoryName}</div>
                <div className="segment-grid">
                  {previewInfo.segments.map((s, i) => <div key={`s-${i}`} className="segment-block"><div className="segment-number">分段 {i + 1}</div><div className="segment-content">{s.content}</div></div>)}
                </div>
                <div className="section-title" style={{ marginTop: 12 }}>分片预览（TOKEN）</div>
                <div className="segment-grid">
                  {previewInfo.chunks.map((s, i) => <div key={`c-${i}`} className="segment-block"><div className="segment-number">分片 {i + 1}</div><div className="segment-content">{s.content}</div></div>)}
                </div>
              </div>
            )}
          </div>
        )}

        {section === "hotwords" && (
          <div className="column">
            <h2>热词搜索</h2>
            {hotwords.map((w) => <div key={w.keyword} className="list-card"><strong>{w.keyword}</strong><span>热度: {w.score}</span></div>)}
          </div>
        )}

        {section === "config" && (
          <div className="column">
            <h2>检索策略配置</h2>
            <div className="param-group">
              <div className="param-item"><label>编码</label><input value={strategyForm.strategyCode} disabled={Boolean(editingCode)} onChange={(e) => setStrategyForm({ ...strategyForm, strategyCode: e.target.value })} /></div>
              <div className="param-item"><label>名称</label><input value={strategyForm.name} onChange={(e) => setStrategyForm({ ...strategyForm, name: e.target.value })} /></div>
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
            <table className="data-table" style={{ marginTop: 12 }}><thead><tr><th>编码</th><th>名称</th><th>作用域</th><th>参数</th><th>操作</th></tr></thead><tbody>
              {strategies.map((s) => <tr key={s.strategyCode}><td>{s.strategyCode}</td><td>{s.name}</td><td>{s.scope}</td><td>K={s.recallTopK}/{s.candidateTopK} R={s.rerankTopN} T={s.similarityThreshold}</td><td className="row-actions"><button className="secondary" onClick={() => editStrategy(s)}>编辑</button><button className="secondary" onClick={() => removeStrategy(s)}>删除</button></td></tr>)}
            </tbody></table>
          </div>
        )}

        {section === "advisor" && (
          <div className="column">
            <div className="section-header"><div><h2>人工顾问工作台</h2><p>待接入、处理中、已归档状态流转。</p></div><button onClick={createTicket}>新增工单</button></div>
            <table className="data-table"><thead><tr><th>工单号</th><th>会话</th><th>问题</th><th>状态</th><th>顾问</th><th>操作</th></tr></thead><tbody>
              {tickets.map((t) => <tr key={t.ticketId}><td>{t.ticketId}</td><td>{t.sessionId}</td><td>{t.question}</td><td>{t.status}</td><td>{t.advisorName || "-"}</td><td className="row-actions">{t.status === "WAITING_HUMAN" && <button onClick={() => updateTicket(t, "accept")}>接单</button>}{t.status === "IN_PROGRESS" && <button onClick={() => updateTicket(t, "close")}>结单</button>}{t.status === "CLOSED" && <button className="secondary" disabled>已归档</button>}</td></tr>)}
            </tbody></table>
          </div>
        )}

        {section === "publish" && (
          <div className="column">
            <h2>发布任务</h2>
            {publishTasks.map((task) => <div key={task.taskId} className="list-card"><strong>{task.documentName}</strong><span>{task.status}</span><p>任务号: {task.taskId} / 版本: {task.version}</p></div>)}
          </div>
        )}
      </div>
    </div>
  );
}

function ChatView() {
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState("报账流程是什么？");
  const [sessionId, setSessionId] = useState(() => {
    try {
      return `S-${crypto.randomUUID()}`;
    } catch {
      return `S-${Date.now()}`;
    }
  });
  const [lastIntent, setLastIntent] = useState("");
  const [lastSources, setLastSources] = useState([]);
  const [forceHuman, setForceHuman] = useState(false);
  const [status, setStatus] = useState("");
  const [wsRole, setWsRole] = useState("USER"); // USER=用户侧，ADVISOR=顾问侧
  const [advisorName, setAdvisorName] = useState("李顾问");
  const [ws, setWs] = useState(null);

  useEffect(() => {
    // 前端优先走 WebSocket：体验更像“实时聊天”，也能演示“转人工桥接”的实时对话。
    // wsRole=USER：用户消息可能走 Agent，也可能走桥接（转人工后）
    // wsRole=ADVISOR：顾问消息只走桥接转发，不走 Agent
    const qp = new URLSearchParams({
      sessionId,
      role: wsRole,
      userId: "u-001",
      advisorName: wsRole === "ADVISOR" ? advisorName : ""
    });
    const socket = new WebSocket(`ws://localhost:8082/ws/chat?${qp.toString()}`);
    socket.onopen = () => setStatus("WebSocket connected");
    socket.onclose = () => setStatus("WebSocket closed");
    socket.onerror = () => setStatus("WebSocket error");
    socket.onmessage = (evt) => {
      try {
        const msg = JSON.parse(evt.data);
        if (msg.type === "CHAT") {
          if (msg.intent) setLastIntent(msg.intent);
          if (Array.isArray(msg.sources)) setLastSources(msg.sources);
          // 后端会推回两类消息：用户 echo + AI/顾问回复；前端只需要按顺序追加显示即可。
          setMessages((v) => [...v, { role: msg.role || "SYSTEM", title: msg.title || "消息", body: msg.content }]);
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

  const sendMessage = async () => {
    const text = input.trim();
    if (!text) return;
    setStatus("");
    // 本地先追加一条 echo（避免等待网络返回时界面空白）
    setMessages((v) => [
      ...v,
      { role: wsRole, title: wsRole === "ADVISOR" ? `顾问(${advisorName || "未命名"})` : "用户", body: text }
    ]);
    setInput("");

    try {
      if (ws && ws.readyState === WebSocket.OPEN) {
        // WS 发送给后端：后端会路由到 Agent 或桥接给顾问，并把结果推回来。
        ws.send(JSON.stringify({
          type: "CHAT",
          sessionId,
          role: wsRole,
          userId: "u-001",
          advisorName: wsRole === "ADVISOR" ? advisorName : undefined,
          knowledgeBaseId: "kb-001",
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
        const res = await fetch(`${CHAT_API}/send`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            sessionId: sessionId || null,
            userId: "u-001",
            knowledgeBaseId: "kb-001",
            traceId: `t-${Date.now()}`,
            inputType: "text",
            content: text,
            forceHuman
          })
        });

        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        const data = await res.json();
        setLastIntent(data.intent || "");
        setLastSources(Array.isArray(data.sources) ? data.sources : []);
        setMessages((v) => [...v, { role: "assistant", title: "AI", body: data.message || "（空响应）" }]);
      }
    } catch (e) {
      setStatus(`发送失败: ${e?.message || "unknown error"}`);
      setMessages((v) => [...v, { role: "assistant", title: "系统", body: "后端调用失败，请检查 chat-gateway-server 是否启动（8082）。" }]);
    }
  };

  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>意图识别</h2>
        <p>当前意图: {lastIntent || "-"}</p>
        <p>会话: {sessionId ? sessionId.slice(0, 12) + "..." : "-"}</p>
        <div className="form-group">
          <label>会话ID（同一会话用于桥接）</label>
          <input value={sessionId} onChange={(e) => setSessionId(e.target.value)} />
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
          <h2>消息区</h2>
          {messages.map((m, i) => <div key={i} className="message">{m.title}: {m.body}</div>)}
          <div className="input-area"><input value={input} onChange={(e) => setInput(e.target.value)} /><button onClick={sendMessage}>发送</button></div>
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
          <h2>表单输入</h2>
          <div className="form-group"><label>用户信息</label><input defaultValue="张三 / 解决方案事业部" /></div>
          <div className="form-group"><label>报销事由</label><input defaultValue="客户拜访差旅费" /></div>
          <div className="form-group"><label>上传发票</label><input type="file" /></div>
          <div className="button-row"><button className="secondary" onClick={() => setStep((v) => Math.max(0, v - 1))}>上一步</button><button onClick={() => setStep((v) => Math.min(agentSteps.length - 1, v + 1))}>下一步</button></div>
        </div>
        <div className="column">
          <h2>状态提示</h2>
          <div className="list-card"><strong>当前状态</strong><span>{agentSteps[step]}</span></div>
          <div className="list-card"><strong>报账单号</strong><span>#EXP-20260423-0019</span></div>
          <div className="list-card"><strong>说明</strong><span>当前页面用于演示状态机步骤推进，暂不对接后端。</span></div>
        </div>
      </div>
    </div>
  );
}

export default App;
