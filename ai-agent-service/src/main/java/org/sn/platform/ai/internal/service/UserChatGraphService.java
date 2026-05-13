package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncEdgeAction;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.agent.AgentOutput;
import org.sn.platform.ai.internal.agent.ExpenseAgent;
import org.sn.platform.ai.internal.agent.GroupAdviceAgent;
import org.sn.platform.ai.internal.agent.HumanHandoffAgent;
import org.sn.platform.ai.internal.config.AgentLoopProperties;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.IntentType;
import org.sn.platform.ai.internal.dto.NextAction;
import org.sn.platform.ai.internal.dto.RouteResult;
import org.sn.platform.ai.internal.dto.exec.AgentAction;
import org.sn.platform.ai.internal.dto.exec.AgentActionType;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.trace.ReAct;
import org.springframework.stereotype.Service;

/**
 * 用户聊天顶层 LangGraph4J 编排图。
 * <p>
 * 网关仍然只调用 /internal/agent/execute；这里负责把 Router、RAG、报账、转人工、
 * 讨论组等能力组织成可演进的图节点。具体业务能力仍复用现有服务，避免把图框架
 * 和业务实现一次性绑死。
 */
@Service
public class UserChatGraphService {

    private static final Logger log = LoggerFactory.getLogger(UserChatGraphService.class);

    /*
     * 下面这几个常量只服务于“报账流程续跑判断”：
     * 如果用户当前会话或用户维度下有未完成的报账 case，而本轮输入又像是在补材料、
     * 补金额、说“继续/上次/刚才”，就直接回到报账分支，不再重新走 Router。
     */
    private static final Pattern AMOUNT_ONLY_PATTERN = Pattern.compile("^[0-9]+(?:\\.[0-9]{1,2})?$");
    private static final Set<String> EXPENSE_RESUME_PHRASES = Set.of(
            "继续", "接着", "上次", "刚才", "上一笔", "上一个"
    );
    private static final Set<String> EXPENSE_DOMAIN_TERMS = Set.of(
            "报账", "报销", "发票", "成本中心", "影像", "金额", "费用", "报销单"
    );
    private static final Pattern COST_CENTER_PATTERN = Pattern.compile("(?i)\\bcc\\s*[-_]?[a-z0-9]+\\b");

    private final RouterAgentService routerAgentService;
    private final RagAgentService ragAgentService;
    private final HumanHandoffAgent humanHandoffAgent;
    private final GroupAdviceAgent groupAdviceAgent;
    private final ExpenseAgent expenseAgent;
    private final AgentRunStore agentRunStore;
    private final AgentLoopProperties loopProps;
    private final ExpenseFlowService expenseFlowService;

    /*
     * 编译后的 LangGraph4J 图。
     * 构造函数里 buildGraph() 只执行一次；每次用户请求进来时，用 graph.invoke(...)
     * 创建本次运行的状态并跑完整个图。
     */
    private final org.bsc.langgraph4j.CompiledGraph<AgentState> graph;

    public UserChatGraphService(
            RouterAgentService routerAgentService,
            RagAgentService ragAgentService,
            HumanHandoffAgent humanHandoffAgent,
            GroupAdviceAgent groupAdviceAgent,
            ExpenseAgent expenseAgent,
            AgentRunStore agentRunStore,
            AgentLoopProperties loopProps,
            ExpenseFlowService expenseFlowService
    ) throws Exception {
        this.routerAgentService = routerAgentService;
        this.ragAgentService = ragAgentService;
        this.humanHandoffAgent = humanHandoffAgent;
        this.groupAdviceAgent = groupAdviceAgent;
        this.expenseAgent = expenseAgent;
        this.agentRunStore = agentRunStore;
        this.loopProps = loopProps;
        this.expenseFlowService = expenseFlowService;
        this.graph = buildGraph();
    }

    public AgentExecuteResponse execute(AgentExecuteRequest request) {
        String runId = "RUN-" + UUID.randomUUID();
        log.info("[UserChatGraph] 开始执行 runId={} sessionId={} userId={} knowledgeBaseId={} forceHuman={} inputType={} content={}",
                runId,
                request == null || request.input() == null ? null : request.input().sessionId(),
                request == null || request.input() == null ? null : request.input().userId(),
                request == null || request.input() == null ? null : request.input().knowledgeBaseId(),
                request != null && request.input() != null && request.input().forceHuman(),
                request == null || request.input() == null ? null : request.input().inputType(),
                trim(request == null || request.input() == null ? null : request.input().content(), 200));

        /*
         * 这是图的初始消息对象。LangGraph4J 底层仍然用 AgentState 保存数据，
         * 但我们只放一个 context 对象，后续所有节点都读写这个对象。
         * 这样比在图里散落 request/runId/route/output 等多个 Map key 更容易读。
         */
        UserChatGraphContext context = new UserChatGraphContext(
                runId,
                request,
                loopProps == null ? 8 : Math.max(1, loopProps.getMaxSteps())
        );
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("context", context);

        AgentState finalState = graph.invoke(input, RunnableConfig.builder()
                        .threadId(resolveThreadId(request, runId))
                        .build())
                .orElseThrow(() -> new IllegalStateException("user chat graph produced no state"));

        /*
         * finalize 节点会把 route/output/steps 统一组装成 AgentExecuteResponse，
         * 所以这里最终只从 state 里取 response 返回给 Controller。
         */
        UserChatGraphContext finalContext = context(finalState);
        AgentExecuteResponse response = finalContext.getResponse();
        if (response == null) {
            throw new IllegalStateException("user chat graph produced no response");
        }
        log.info("[UserChatGraph] 执行结束 runId={} intent={} nextAction={} confidence={} needHuman={} requiredSlots={} actionsCount={} message={}",
                runId, response.intent(), response.nextAction(), response.confidence(), response.needHuman(),
                response.requiredSlots(), response.actions() == null ? 0 : response.actions().size(), trim(response.message(), 240));
        return response;
    }

    private org.bsc.langgraph4j.CompiledGraph<AgentState> buildGraph() throws Exception {
        /*
         * schema 定义了图运行期间允许存放哪些状态字段。
         * 这里故意只放一个 context 字段：节点之间传递的是 UserChatGraphContext 对象。
         * 业务状态字段都集中在 UserChatGraphContext 里，中文注释也集中在那里维护。
         */
        Map<String, org.bsc.langgraph4j.state.Channel<?>> schema = new LinkedHashMap<>();
        schema.put("context", Channels.base(UserChatGraphContext::new));

        /*
         * 图结构：
         *
         * START
         *   -> detect_active_flow
         *      如果发现要续跑报账 -> expense
         *      否则 -> route
         *   -> route
         *      按意图分到 rag / human_handoff / group_advice / expense
         *   -> finalize
         *   -> END
         *
         * 现在每个分支基本是一跳完成；后面如果某个 Agent 变复杂，可以继续把
         * rag、expense 等节点拆成更多子节点，不影响网关接口。
         */
        StateGraph<AgentState> stateGraph = new StateGraph<>(schema, AgentState::new)
                .addNode("detect_active_flow", AsyncNodeAction.node_async(this::detectActiveFlow))
                .addNode("route", AsyncNodeAction.node_async(this::route))
                .addNode("rag", AsyncNodeAction.node_async(this::rag))
                .addNode("human_handoff", AsyncNodeAction.node_async(this::humanHandoff))
                .addNode("group_advice", AsyncNodeAction.node_async(this::groupAdvice))
                .addNode("expense", AsyncNodeAction.node_async(this::expense))
                .addNode("finalize", AsyncNodeAction.node_async(this::finalizeResponse))
                .addEdge(GraphDefinition.START, "detect_active_flow")
                .addConditionalEdges("detect_active_flow", AsyncEdgeAction.edge_async(this::routeAfterActiveFlow), Map.of(
                        "expense", "expense",
                        "route", "route"
                ))
                .addConditionalEdges("route", AsyncEdgeAction.edge_async(this::routeAfterRouter), Map.of(
                        "rag", "rag",
                        "human_handoff", "human_handoff",
                        "group_advice", "group_advice",
                        "expense", "expense"
                ))
                .addEdge("rag", "finalize")
                .addEdge("human_handoff", "finalize")
                .addEdge("group_advice", "finalize")
                .addEdge("expense", "finalize")
                .addEdge("finalize", GraphDefinition.END);
        return stateGraph.compile();
    }

    /**
     * 节点 1：检查是否应该跳过 Router，直接续跑未完成的报账流程。
     * <p>
     * 为什么放在 Router 前面：
     * 用户在报账流程里补一句“500”或“继续”，Router 很可能识别不出这是报账。
     * 所以先查已有流程状态，只要当前输入像是在续接，就直接回到 expense 分支。
     */
    private Map<String, Object> detectActiveFlow(AgentState state) {
        UserChatGraphContext context = context(state);
        AgentExecuteRequest request = context.getRequest();
        List<AgentStepLogDto> steps = context.getSteps();
        if (request == null || request.input() == null) {
            return Map.of();
        }
        var activeExpense = expenseFlowService.findActiveCase(request.input().sessionId(), request.input().userId());
        if (activeExpense.isEmpty() || !shouldResumeExpenseFlow(request.input(), activeExpense.get())) {
            return Map.of();
        }
        log.info("[UserChatGraph] 命中未完成报账 case，直接续跑 runId={} caseId={} status={} inputSessionId={} caseSessionId={}",
                context.getRunId(), activeExpense.get().getCaseId(), activeExpense.get().getStatus(),
                request.input().sessionId(), activeExpense.get().getSessionId());
        steps.add(ReAct.thought("ROUTER", "检测到该会话存在未完成的报账 case，跳过路由直接继续推进", details(
                "caseId", activeExpense.get().getCaseId(),
                "status", activeExpense.get().getStatus(),
                "inputSessionId", request.input().sessionId(),
                "caseSessionId", activeExpense.get().getSessionId()
        )));
        RouteResult route = new RouteResult(
                IntentType.EXPENSE_REIMBURSEMENT,
                0.9,
                "Continue expense flow (active case exists).",
                List.of(),
                NextAction.START_EXPENSE_FLOW
        );
        context.setActiveExpense(activeExpense.get());
        context.setRoute(route);
        return updateContext(context);
    }

    /**
     * detect_active_flow 节点后的条件边。
     * <p>
     * 返回值必须和 buildGraph() 里 addConditionalEdges 的 Map key 对上：
     * "expense" -> 进入报账分支，"route" -> 正常走意图识别。
     */
    private String routeAfterActiveFlow(AgentState state) {
        return context(state).getActiveExpense() == null ? "route" : "expense";
    }

    /**
     * 节点 2：调用 RouterAgentService 做意图识别。
     * <p>
     * 当前 RouterAgentService 内部已经包含规则、LLM 分类器、Embedding 分类器等策略，
     * 图里只把它当作一个节点调用，并把结果放到 context.route。
     */
    private Map<String, Object> route(AgentState state) {
        UserChatGraphContext context = context(state);
        AgentExecuteRequest request = context.getRequest();
        List<AgentStepLogDto> steps = context.getSteps();
        steps.add(ReAct.thought("ROUTER", "分析用户输入并选择意图路由（优先规则，其次 LLM/Embedding 语义分类）", details(
                "runId", context.getRunId(),
                "sessionId", request == null || request.input() == null ? null : request.input().sessionId(),
                "userId", request == null || request.input() == null ? null : request.input().userId()
        )));
        steps.add(ReAct.action("ROUTER", "调用 RouterAgentService.route()", details(
                "runId", context.getRunId()
        )));
        RouteResult route = routerAgentService.route(request == null ? null : request.input());
        log.info("[UserChatGraph] 路由完成 runId={} intent={} nextAction={} confidence={} reason={} requiredSlots={}",
                context.getRunId(), route.intent(), route.nextAction(), route.confidence(), route.reason(), route.requiredSlots());
        steps.add(ReAct.observation("ROUTER", "意图识别完成：" + route.intent().name(), details(
                "intent", route.intent().name(),
                "confidence", route.confidence(),
                "reason", route.reason(),
                "nextAction", route.nextAction() == null ? null : route.nextAction().name(),
                "requiredSlots", route.requiredSlots()
        )));
        context.setRoute(route);
        return updateContext(context);
    }

    /**
     * route 节点后的条件边。
     * <p>
     * RouteResult.intent 决定后面跑哪个业务分支：
     * GENERAL_QA -> RAG 问答
     * HUMAN_HANDOFF -> 转人工
     * GROUP_DISCUSSION -> 讨论组建议
     * EXPENSE_REIMBURSEMENT -> 报账流程
     */
    private String routeAfterRouter(AgentState state) {
        RouteResult route = context(state).getRoute();
        if (route == null || route.intent() == null) {
            return "rag";
        }
        return switch (route.intent()) {
            case GENERAL_QA -> "rag";
            case HUMAN_HANDOFF -> "human_handoff";
            case GROUP_DISCUSSION -> "group_advice";
            case EXPENSE_REIMBURSEMENT -> "expense";
        };
    }

    /**
     * RAG 分支节点：普通知识问答。
     * <p>
     * 这里暂时不把 RAG 内部拆成多个图节点，因为 RagAgentService 已经封装了
     * 检索、二次召回、证据整理、模型生成等步骤。顶层图只负责“什么时候调用它”。
     */
    private Map<String, Object> rag(AgentState state) {
        UserChatGraphContext context = context(state);
        AgentExecuteRequest request = context.getRequest();
        List<AgentStepLogDto> steps = context.getSteps();
        steps.add(ReAct.thought("LOOP", "开始第 1 轮推理/行动/观察", ReAct.loop(1, context.getMaxSteps(), true, null)));
        steps.add(ReAct.thought("RAG", "进入普通问答分支：准备检索知识片段并生成可解释答复（MVP 模板）", details(
                "knowledgeBaseId", request == null || request.input() == null ? null : request.input().knowledgeBaseId()
        )));
        steps.add(ReAct.action("RAG", "调用 RagAgentService.answer()（内部会做向量检索；未启用向量库则降级）", details(
                "topK", 4
        )));
        ChatInput input = request == null ? null : request.input();
        var rag = ragAgentService.answer(new org.sn.platform.ai.internal.dto.RagAnswerRequest(
                input == null ? "" : input.content(),
                input == null ? null : input.sessionId(),
                input == null ? null : input.userId(),
                input == null ? null : input.knowledgeBaseId(),
                input == null ? null : input.traceId()
        ));
        steps.add(ReAct.observation("RAG", "RAG 完成：返回答案与溯源", details(
                "confidence", rag.confidence(),
                "needHuman", rag.needHuman(),
                "sourcesCount", rag.sources() == null ? 0 : rag.sources().size()
        )));
        List<AgentAction> actions = new ArrayList<>();
        actions.add(new AgentAction(AgentActionType.ANSWER_WITH_RAG, Map.of()));
        if (rag.needHuman()) {
            // RAG 自己判断置信度不足或场景有风险时，给网关一个创建人工工单的动作建议。
            actions.add(new AgentAction(AgentActionType.CREATE_HUMAN_TICKET, Map.of("reason", "rag_need_human")));
        }
        steps.add(ReAct.observation("LOOP", "本轮已得到可返回结果，结束循环", ReAct.loop(1, context.getMaxSteps(), false, "branch_complete")));
        AgentOutput out = new AgentOutput(
                rag.answer(),
                rag.sources(),
                actions,
                List.of(),
                rag.needHuman(),
                rag.followUpSuggestion()
        );
        context.setOutput(out);
        return updateContext(context);
    }

    /**
     * 转人工分支节点。
     * <p>
     * ai-agent-service 只输出 CREATE_HUMAN_TICKET 动作建议；
     * 真正创建工单的动作仍由 chat-gateway-server 执行。
     */
    private Map<String, Object> humanHandoff(AgentState state) {
        startLoop(state);
        UserChatGraphContext context = context(state);
        return branchOutput(state, humanHandoffAgent.handoff(
                context.getRequest().input(),
                context.getRoute().confidence(),
                context.getSteps()
        ));
    }

    /**
     * 讨论组建议分支节点。
     * <p>
     * 当前是 MVP 建议文本，不真实建群；后面可以在这个节点后追加“创建群/通知成员”等节点。
     */
    private Map<String, Object> groupAdvice(AgentState state) {
        startLoop(state);
        UserChatGraphContext context = context(state);
        return branchOutput(state, groupAdviceAgent.suggest(
                context.getRequest().input(),
                context.getRoute().confidence(),
                context.getSteps()
        ));
    }

    /**
     * 报账分支节点。
     * <p>
     * 这里没有直接写报账状态机，而是委托给 ExpenseAgent。
     * ExpenseAgent 内部再走 ExpenseFlowService / ExpenseLangGraphService，
     * 也就是“顶层用户聊天图”调用“报账子图/子流程”。
     */
    private Map<String, Object> expense(AgentState state) {
        startLoop(state);
        UserChatGraphContext context = context(state);
        RouteResult route = context.getRoute();
        AgentOutput out = expenseAgent.start(
                context.getRunId(),
                context.getRequest().input(),
                route == null ? 0.9 : route.confidence(),
                route == null ? List.of() : route.requiredSlots(),
                context.getSteps(),
                context.getMaxSteps()
        );
        return branchOutput(state, out);
    }

    /**
     * 记录一轮 ReAct loop 的开始。
     * <p>
     * 现在顶层图大部分分支一轮就结束，但保留 loop 日志是为了后面接入
     * 多步 Agent 时，前端和日志能继续复用同一种步骤格式。
     */
    private void startLoop(AgentState state) {
        UserChatGraphContext context = context(state);
        context.getSteps().add(ReAct.thought("LOOP", "开始第 1 轮推理/行动/观察", ReAct.loop(1, context.getMaxSteps(), true, null)));
    }

    /**
     * 业务分支统一出口。
     * <p>
     * 每个分支最终都产出 AgentOutput，这里负责把它写入 context.output，
     * 再交给 finalizeResponse 统一组装最终响应。
     */
    private Map<String, Object> branchOutput(AgentState state, AgentOutput out) {
        UserChatGraphContext context = context(state);
        List<AgentStepLogDto> steps = context.getSteps();
        steps.add(ReAct.observation("LOOP", "本轮已得到可返回结果，结束循环", ReAct.loop(1, context.getMaxSteps(), false, "branch_complete")));
        context.setOutput(out);
        return updateContext(context);
    }

    /**
     * 最终汇总节点。
     * <p>
     * 这个节点做三件事：
     * 1. 把 RouteResult + AgentOutput + steps 组装成 AgentExecuteResponse；
     * 2. 做少量统一兜底，例如 route/output 缺失时避免 NPE；
     * 3. 保存本轮 Agent 运行记录，便于联调和后续审计。
     */
    private Map<String, Object> finalizeResponse(AgentState state) {
        UserChatGraphContext context = context(state);
        String runId = context.getRunId();
        AgentExecuteRequest request = context.getRequest();
        RouteResult route = context.getRoute();
        AgentOutput out = context.getOutput();
        List<AgentStepLogDto> steps = context.getSteps();
        if (route == null) {
            route = new RouteResult(IntentType.GENERAL_QA, 0.0, "Route missing.", List.of(), NextAction.ANSWER_WITH_RAG);
            context.setRoute(route);
        }
        if (out == null) {
            out = new AgentOutput("（MVP）执行失败：未生成结果。", List.of(), List.of(), List.of(), true, "请重试或转人工。");
            context.setOutput(out);
            steps.add(ReAct.observation("LOOP", "未生成 AgentOutput，触发兜底", ReAct.loop(0, context.getMaxSteps(), false, "out==null")));
        }
        NextAction nextAction = route.nextAction();
        double confidence = route.confidence();
        if (route.intent() == IntentType.GENERAL_QA) {
            // 普通问答下，如果 RAG 判断需要转人工，就降低最终置信度，便于网关/前端展示风险。
            confidence = out.needHuman() ? Math.min(confidence, 0.45) : confidence;
        }
        steps.add(ReAct.observation("ORCH", "编排完成：输出最终 message/actions/steps", details(
                "runId", runId,
                "finalIntent", route.intent().name(),
                "actionsCount", out.actions() == null ? 0 : out.actions().size()
        )));
        List<AgentStepLogDto> frozenSteps = List.copyOf(steps);
        AgentExecuteResponse response = new AgentExecuteResponse(
                runId,
                route.intent(),
                nextAction,
                confidence,
                out.message(),
                out.sources(),
                out.needHuman(),
                out.followUpSuggestion(),
                out.requiredSlots(),
                out.actions(),
                findInteractionPayload(out.actions()),
                frozenSteps
        );
        try {
            agentRunStore.save(request, response);
        } catch (Exception ignored) {
            log.warn("[UserChatGraph] 保存 run 记录失败 runId={} error={}", runId, ignored.getMessage());
        }
        context.setSteps(frozenSteps);
        context.setResponse(response);
        return updateContext(context);
    }

    /**
     * 判断当前输入是否像是在继续一个未完成的报账流程。
     * <p>
     * 判断依据不是单一条件，而是多个信号累计：
     * 同 session、表单提交、slotValues、金额、成本中心、报账关键词、继续类表达等。
     */
    private boolean shouldResumeExpenseFlow(ChatInput input, org.sn.platform.ai.internal.persistence.ExpenseCaseEntity activeExpense) {
        if (input == null || activeExpense == null) {
            return false;
        }
        if (input.sessionId() != null && input.sessionId().equals(activeExpense.getSessionId())) {
            return true;
        }
        if (input.slotValues() != null && !input.slotValues().isEmpty()) {
            return true;
        }
        if ("form".equalsIgnoreCase(input.inputType())) {
            return true;
        }
        String text = input.content() == null ? "" : input.content().trim().toLowerCase();
        if (text.isBlank()) {
            return false;
        }
        int signalScore = 0;
        if (matchesAnyPhrase(text, EXPENSE_RESUME_PHRASES)) {
            signalScore += 2;
        }
        if (matchesAnyPhrase(text, EXPENSE_DOMAIN_TERMS)) {
            signalScore += 2;
        }
        if (AMOUNT_ONLY_PATTERN.matcher(text).matches()) {
            signalScore += 2;
        }
        if (COST_CENTER_PATTERN.matcher(text).find()) {
            signalScore += 2;
        }
        if (activeExpense.getStatus() != null && !"COLLECTING".equalsIgnoreCase(activeExpense.getStatus())) {
            signalScore += 1;
        }
        return signalScore >= 2;
    }

    private boolean matchesAnyPhrase(String text, Set<String> phrases) {
        if (text == null || text.isBlank() || phrases == null || phrases.isEmpty()) {
            return false;
        }
        return phrases.stream().anyMatch(text::contains);
    }

    private static Map<String, Object> findInteractionPayload(List<AgentAction> actions) {
        if (actions == null) {
            return Map.of();
        }
        return actions.stream()
                .filter(a -> a != null && a.type() == AgentActionType.ASK_CLARIFYING_QUESTION && a.payload() != null)
                .map(AgentAction::payload)
                .findFirst()
                .orElse(Map.of());
    }

    /*
     * 下面是一组从 AgentState 里取值的小工具方法。
     * LangGraph4J 的 state 是 Map<String, Object>，直接到处写字符串 key 容易看乱，
     * 所以集中封装一下，阅读节点代码时能更清楚地看到业务含义。
     */

    private static UserChatGraphContext context(AgentState state) {
        return state.<UserChatGraphContext>value("context").orElseGet(UserChatGraphContext::new);
    }

    private static Map<String, Object> updateContext(UserChatGraphContext context) {
        return Map.of("context", context);
    }

    private static String resolveThreadId(AgentExecuteRequest request, String runId) {
        /*
         * threadId 是 LangGraph4J 的运行线程标识。
         * 当前顶层图没有启用 checkpoint，但先用 sessionId 作为 threadId，
         * 后续如果要给顶层图加 checkpoint/resume，就不用再改调用方式。
         */
        if (request != null && request.input() != null && request.input().sessionId() != null && !request.input().sessionId().isBlank()) {
            return request.input().sessionId();
        }
        return runId;
    }

    /**
     * 构造日志 details 用的 Map。
     * <p>
     * keepNull=false：空值不放进去，日志更干净。
     */
    private static Map<String, Object> details(Object... kvPairs) {
        return map(false, kvPairs);
    }

    private static Map<String, Object> map(boolean keepNull, Object... kvPairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (kvPairs == null) {
            return out;
        }
        for (int i = 0; i + 1 < kvPairs.length; i += 2) {
            Object key = kvPairs[i];
            Object value = kvPairs[i + 1];
            if (key == null || (!keepNull && value == null)) {
                continue;
            }
            out.put(String.valueOf(key), value);
        }
        return out;
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }
}
