# Demo 实操任务

这份清单只围绕 `agent-collab-demo` 展开。目标不是堆功能，而是让你每做一步都能对应一个面试点。

## Task 1：读懂现有最小闭环

任务目标：

- 跑通 `Main`
- 跑通 `--self-test`
- 理解输入、分类、路由、分支执行、输出日志

完成标准：

- 你能口头讲出一次请求在 demo 里的完整调用路径
- 你能解释为什么 `Router` 持有的是 `IntentClassifier` 列表

## Task 2：新增一个意图

建议新增：

- `LEAVE_APPROVAL`
- 或 `IT_SUPPORT`

改动点：

- `IntentType`
- `NextAction`
- `RuleIntentClassifier`
- `OpenAiCompatibleClient.systemPrompt`
- `OpenAiCompatibleLlmIntentClassifier.toRouteResult`
- `AgentOrchestrator.handle`
- 自测样例

面试价值：

- 能证明你理解“扩展一个 Agent 能力”的完整改动面

## Task 3：把报销分支改成真正的多轮状态推进

建议状态：

- `DRAFT`
- `WAIT_INVOICE`
- `WAIT_AMOUNT`
- `READY_TO_SUBMIT`
- `SUBMITTED`

建议补充：

- `ExpenseState`
- `ExpenseContext`
- `ExpenseFlowAgent`

面试价值：

- 这是“从意图分类 demo 升级到业务 Agent”的关键证明

## Task 4：加 mock tool

建议工具：

- `searchPolicy(keyword)`
- `createHumanTicket(userId, reason)`
- `submitExpense(invoice, amount)`

要点：

- 工具入参要结构化
- 工具返回要区分成功、失败、可重试
- 工具调用不要直接散落在 `Main`

面试价值：

- 能把 Tool Calling 讲具体，而不是停留在概念

## Task 5：做一个简易评测集

建议至少覆盖：

- 正常问答
- 模糊表达
- 混合意图
- 缺槽位输入
- 误导性输入

建议产出：

- 一个测试样例表
- 一组预期路由结果
- 一份误判分析

面试价值：

- 你能回答“怎么知道系统真的变好了”

## Task 6：做一个协作版多 Agent demo

建议角色：

- `PlannerAgent`
- `SpecialistAgent`
- `ReviewerAgent`

建议流程：

1. Planner 识别任务类型
2. Specialist 执行具体任务
3. Reviewer 检查结果完整性

面试价值：

- 你能从单 Agent 过渡到多 Agent，不再只会讲概念

## 推荐执行顺序

1. 先完成 Task 1 和 Task 2
2. 再完成 Task 3 和 Task 4
3. 最后做 Task 5 和 Task 6

## 最终项目包装建议

如果你按上面推进，最后可以把这个模块包装成三层成果：

- V1：最小路由闭环
- V2：带状态的业务 Agent
- V3：带工具和评测的协作 Agent
