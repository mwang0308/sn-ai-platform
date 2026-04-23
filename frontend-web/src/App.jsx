import { useMemo, useState } from "react";
import {
  adminHotwords,
  agentSteps,
  chatMessages,
  documentDirectories,
  retrievalStrategies,
  uploadChunks
} from "./mockData";

const adminSections = [
  { key: "directory", label: "目录管理" },
  { key: "hotwords", label: "热词搜索" },
  { key: "config", label: "系统配置" }
];

const viewTabs = [
  { key: "admin", label: "后台管理" },
  { key: "chat", label: "聊天室" },
  { key: "expense", label: "报账Agent" }
];

function App() {
  const [activeView, setActiveView] = useState("admin");

  return (
    <div className="app">
      <header className="header">
        <div className="header-title">企业级智能客服与知识库系统</div>
        <div className="nav-buttons">
          {viewTabs.map((tab) => (
            <button
              key={tab.key}
              className={activeView === tab.key ? "active" : ""}
              onClick={() => setActiveView(tab.key)}
            >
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
  const [activeSection, setActiveSection] = useState("directory");
  const [selectedDirectory, setSelectedDirectory] = useState("");
  const [modalOpen, setModalOpen] = useState(false);
  const [stage, setStage] = useState("upload");
  const [chunkRule, setChunkRule] = useState("TOKEN");
  const [uploaded, setUploaded] = useState(false);
  const [chunkConfig, setChunkConfig] = useState({
    tokenSize: 800,
    tokenOverlap: 200,
    minChunk: 100,
    targetSize: 800,
    parentSize: 1800,
    childSize: 800,
    childOverlap: 200
  });

  const currentChunks = useMemo(() => uploadChunks[chunkRule] || uploadChunks.TOKEN, [chunkRule]);

  const updateChunkConfig = (key, value) => {
    setChunkConfig((current) => ({
      ...current,
      [key]: Number(value)
    }));
  };

  const openUpload = (directoryName) => {
    setSelectedDirectory(directoryName);
    setModalOpen(true);
    setStage("upload");
    setUploaded(false);
    setChunkRule("TOKEN");
  };

  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>后台管理</h2>
        <ul>
          {adminSections.map((section) => (
            <li
              key={section.key}
              className={activeSection === section.key ? "selected" : ""}
              onClick={() => setActiveSection(section.key)}
            >
              {section.label}
            </li>
          ))}
        </ul>
      </aside>

      <div className="right-content">
        {activeSection === "directory" && (
          <div className="column">
            <div className="section-header">
              <div>
                <h2>目录管理</h2>
                <p>创建/编辑/删除目录，支持文档上传、分段预览和分片预览。</p>
              </div>
              <button>新建目录</button>
            </div>
            <table className="data-table">
              <thead>
                <tr>
                  <th>目录名称</th>
                  <th>文档数量</th>
                  <th>说明</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {documentDirectories.map((item) => (
                  <tr key={item.name}>
                    <td>{item.name}</td>
                    <td>{item.count}</td>
                    <td>{item.description}</td>
                    <td className="row-actions">
                      <button onClick={() => openUpload(item.name)}>上传知识</button>
                      <button className="secondary">编辑</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {activeSection === "hotwords" && (
          <div className="column">
            <h2>热词搜索</h2>
            <p>查看用户提问中的热门关键词统计</p>
            <div className="hotword-list">
              {adminHotwords.map((word) => (
                <div key={word.name} className="list-card">
                  <strong>{word.name}</strong>
                  <span>热度: {word.score}</span>
                </div>
              ))}
            </div>
          </div>
        )}

        {activeSection === "config" && (
          <div className="column">
            <h2>系统配置</h2>
            <p>配置系统参数和检索方式</p>
            <div className="config-list">
              {retrievalStrategies.map((item) => (
                <div key={item.name} className="list-card">
                  <strong>{item.name}</strong>
                  <span>{item.scope}</span>
                  <p>{item.description}</p>
                </div>
              ))}
            </div>
          </div>
        )}
      </div>

      {modalOpen && (
        <div className="modal" onClick={() => setModalOpen(false)}>
          <div className="modal-content" onClick={(event) => event.stopPropagation()}>
            <div className="modal-header">
              <h2>上传知识到「{selectedDirectory}」</h2>
              <span className="close" onClick={() => setModalOpen(false)}>
                ×
              </span>
            </div>

            {stage === "upload" && (
              <div className="modal-body">
                <div className="upload-area">
                  点击或拖拽上传文件
                  <span>支持 doc、docx、pdf、xlsx、csv、md 格式</span>
                </div>

                <div className="preview-block">
                  <div className="section-title">文件分段预览（按 2M 分段）</div>
                  <div className="segment-grid">
                    {uploadChunks.FILE_SEGMENTS.map((segment, index) => (
                      <div key={index} className="segment-block">
                        <div className="segment-number">分段 {index + 1}</div>
                        <div className="segment-content">{segment}</div>
                      </div>
                    ))}
                  </div>
                </div>

                <div className="button-row">
                  <button onClick={() => setUploaded(true)}>模拟上传</button>
                  <button
                    className="secondary"
                    onClick={() => setStage("chunk")}
                    disabled={!uploaded}
                  >
                    开始分片配置
                  </button>
                </div>
              </div>
            )}

            {stage === "chunk" && (
              <div className="modal-body">
                <div className="toolbar">
                  <div className="toolbar-main">
                    <div className="toolbar-field">
                      <label htmlFor="chunk-rule">分片策略:</label>
                      <select
                        id="chunk-rule"
                        value={chunkRule}
                        onChange={(event) => setChunkRule(event.target.value)}
                      >
                        <option value="TOKEN">固定长度</option>
                        <option value="SENTENCE">句子</option>
                        <option value="PARAGRAPH">段落</option>
                        <option value="RECURSIVE">递归</option>
                        <option value="HEADING">标题</option>
                        <option value="PARENT_CHILD">父子</option>
                      </select>
                    </div>
                    <button className="secondary" onClick={() => setStage("upload")}>
                      返回上传
                    </button>
                  </div>

                  <div className="param-group">
                    {chunkRule === "TOKEN" && (
                      <>
                        <div className="param-item">
                          <label htmlFor="token-size">分片大小</label>
                          <input
                            id="token-size"
                            type="range"
                            min="200"
                            max="2000"
                            step="100"
                            value={chunkConfig.tokenSize}
                            onChange={(event) => updateChunkConfig("tokenSize", event.target.value)}
                          />
                          <span className="param-value">{chunkConfig.tokenSize}字</span>
                        </div>
                        <div className="param-item">
                          <label htmlFor="token-overlap">重叠大小</label>
                          <input
                            id="token-overlap"
                            type="range"
                            min="0"
                            max="600"
                            step="50"
                            value={chunkConfig.tokenOverlap}
                            onChange={(event) =>
                              updateChunkConfig("tokenOverlap", event.target.value)
                            }
                          />
                          <span className="param-value">{chunkConfig.tokenOverlap}字</span>
                        </div>
                        <div className="param-item">
                          <label htmlFor="min-chunk">最小分片</label>
                          <input
                            id="min-chunk"
                            type="range"
                            min="50"
                            max="500"
                            step="50"
                            value={chunkConfig.minChunk}
                            onChange={(event) => updateChunkConfig("minChunk", event.target.value)}
                          />
                          <span className="param-value">{chunkConfig.minChunk}字</span>
                        </div>
                      </>
                    )}

                    {(chunkRule === "SENTENCE" ||
                      chunkRule === "PARAGRAPH" ||
                      chunkRule === "RECURSIVE" ||
                      chunkRule === "HEADING") && (
                      <div className="param-item single">
                        <label htmlFor="target-size">目标大小</label>
                        <input
                          id="target-size"
                          type="range"
                          min="200"
                          max="2000"
                          step="100"
                          value={chunkConfig.targetSize}
                          onChange={(event) => updateChunkConfig("targetSize", event.target.value)}
                        />
                        <span className="param-value">{chunkConfig.targetSize}字</span>
                      </div>
                    )}

                    {chunkRule === "PARENT_CHILD" && (
                      <>
                        <div className="param-item">
                          <label htmlFor="parent-size">父块大小</label>
                          <input
                            id="parent-size"
                            type="range"
                            min="1000"
                            max="3000"
                            step="100"
                            value={chunkConfig.parentSize}
                            onChange={(event) => updateChunkConfig("parentSize", event.target.value)}
                          />
                          <span className="param-value">{chunkConfig.parentSize}字</span>
                        </div>
                        <div className="param-item">
                          <label htmlFor="child-size">子块大小</label>
                          <input
                            id="child-size"
                            type="range"
                            min="200"
                            max="1500"
                            step="100"
                            value={chunkConfig.childSize}
                            onChange={(event) => updateChunkConfig("childSize", event.target.value)}
                          />
                          <span className="param-value">{chunkConfig.childSize}字</span>
                        </div>
                        <div className="param-item">
                          <label htmlFor="child-overlap">子块重叠</label>
                          <input
                            id="child-overlap"
                            type="range"
                            min="0"
                            max="500"
                            step="50"
                            value={chunkConfig.childOverlap}
                            onChange={(event) =>
                              updateChunkConfig("childOverlap", event.target.value)
                            }
                          />
                          <span className="param-value">{chunkConfig.childOverlap}字</span>
                        </div>
                      </>
                    )}
                  </div>
                </div>

                <div className="preview-block">
                  <div className="section-title">内容分片预览</div>
                  <div className="segment-grid">
                    {currentChunks.map((chunk, index) => (
                      <div key={index} className="segment-block">
                        <div className="segment-number">分片 {index + 1}</div>
                        <div className="segment-content">{chunk}</div>
                      </div>
                    ))}
                  </div>
                </div>

                <div className="button-row">
                  <button className="secondary">保存文档</button>
                  <button>发布知识</button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

function ChatView() {
  const [messages, setMessages] = useState(chatMessages);
  const [input, setInput] = useState("报账流程是什么？");
  const [intent, setIntent] = useState("普通聊天");

  const sendMessage = () => {
    if (!input.trim()) {
      return;
    }

    setMessages((current) => [
      ...current,
      { role: "user", title: "用户", body: input },
      {
        role: "assistant",
        title: "AI",
        body: `当前识别意图：${intent}。根据知识库与流程状态继续处理。`
      }
    ]);
    setInput("");
  };

  return (
    <div className="container">
      <aside className="left-sidebar">
        <h2>意图识别</h2>
        <p>当前意图: {intent}</p>
        <div className="intent-buttons">
          {["普通聊天", "转人工", "创建讨论组", "智能报账"].map((item) => (
            <button
              key={item}
              className={intent === item ? "active" : ""}
              onClick={() => setIntent(item)}
            >
              {item}
            </button>
          ))}
        </div>
      </aside>

      <div className="right-content">
        <div className="column">
          <h2>消息区</h2>
          {messages.map((message, index) => (
            <div key={index} className="message">
              {message.title}: {message.body}
            </div>
          ))}
          <div className="input-area">
            <input value={input} onChange={(event) => setInput(event.target.value)} />
            <button onClick={sendMessage}>发送</button>
          </div>
        </div>

        <div className="column">
          <h2>溯源与热词</h2>
          <div className="list-card">
            <strong>参考文档</strong>
            <span>报账流程.pdf 第2段</span>
          </div>
          <div className="list-card">
            <strong>热词</strong>
            <span>报账、流程、审批、发票</span>
          </div>
          <div className="list-card">
            <strong>讨论组建议</strong>
            <span>MVP 阶段仅输出建议，不实际拉群。</span>
          </div>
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
        <div className="progress-track">
          <div className="progress-fill" style={{ width: `${((step + 1) / agentSteps.length) * 100}%` }} />
        </div>
        <ul>
          {agentSteps.map((item, index) => (
            <li key={item} className={index <= step ? "selected" : ""}>
              {index + 1}. {item}
            </li>
          ))}
        </ul>
      </aside>

      <div className="right-content">
        <div className="column">
          <h2>表单输入</h2>
          <div className="form-group">
            <label>用户信息</label>
            <input defaultValue="张三 / 解决方案事业部" />
          </div>
          <div className="form-group">
            <label>报销事由</label>
            <input defaultValue="客户拜访差旅费" />
          </div>
          <div className="form-group">
            <label>上传发票</label>
            <input type="file" />
          </div>
          <div className="button-row">
            <button
              className="secondary"
              onClick={() => setStep((value) => Math.max(0, value - 1))}
            >
              上一步
            </button>
            <button
              onClick={() => setStep((value) => Math.min(agentSteps.length - 1, value + 1))}
            >
              下一步
            </button>
          </div>
        </div>

        <div className="column">
          <h2>状态提示</h2>
          <div className="list-card">
            <strong>当前状态</strong>
            <span>{agentSteps[step]}</span>
          </div>
          <div className="list-card">
            <strong>报账单号</strong>
            <span>#EXP-20260423-0019</span>
          </div>
          <div className="list-card">
            <strong>说明</strong>
            <span>当前页面用于演示状态机步骤推进，暂不对接后端。</span>
          </div>
        </div>
      </div>
    </div>
  );
}

export default App;
