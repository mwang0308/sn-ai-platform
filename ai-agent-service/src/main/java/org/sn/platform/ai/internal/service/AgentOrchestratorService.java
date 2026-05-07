package org.sn.platform.ai.internal.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.agent.AgentOutput;
import org.sn.platform.ai.internal.agent.ExpenseAgent;
import org.sn.platform.ai.internal.agent.GroupAdviceAgent;
import org.sn.platform.ai.internal.agent.HumanHandoffAgent;
import org.sn.platform.ai.internal.config.AgentLoopProperties;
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
 * 多 Agent 编排服务（核心）：
 * <p>
 * Router Agent 负责意图识别与路由决策；子 Agent（RAG/转人工/讨论组/报账）负责各自分支输出。
 * ai-agent-service 只输出“决策 + 建议动作”，关键业务写操作由网关/业务服务执行。
 */
@Service
public class AgentOrchestratorService {

    private static final Logger log = LoggerFactory.getLogger(AgentOrchestratorService.class);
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

    public AgentOrchestratorService(
            RouterAgentService routerAgentService,
            RagAgentService ragAgentService,
            HumanHandoffAgent humanHandoffAgent,
            GroupAdviceAgent groupAdviceAgent,
            ExpenseAgent expenseAgent,
            AgentRunStore agentRunStore,
            AgentLoopProperties loopProps,
            ExpenseFlowService expenseFlowService
    ) {
        this.routerAgentService = routerAgentService;
        this.ragAgentService = ragAgentService;
        this.humanHandoffAgent = humanHandoffAgent;
        this.groupAdviceAgent = groupAdviceAgent;
        this.expenseAgent = expenseAgent;
        this.agentRunStore = agentRunStore;
        this.loopProps = loopProps;
        this.expenseFlowService = expenseFlowService;
    }

    public AgentExecuteResponse execute(AgentExecuteRequest request) {
        String runId = "RUN-" + UUID.randomUUID();
        List<AgentStepLogDto> steps = new ArrayList<>();
        log.info("[AgentOrchestrator] 开始执行 runId={} sessionId={} userId={} knowledgeBaseId={} forceHuman={} inputType={} content={}",
                runId,
                request == null || request.input() == null ? null : request.input().sessionId(),
                request == null || request.input() == null ? null : request.input().userId(),
                request == null || request.input() == null ? null : request.input().knowledgeBaseId(),
                request != null && request.input() != null && request.input().forceHuman(),
                request == null || request.input() == null ? null : request.input().inputType(),
                trim(request == null || request.input() == null ? null : request.input().content(), 200));

        int maxSteps = loopProps == null ? 8 : Math.max(1, loopProps.getMaxSteps());

        // 如果当前会话或该用户存在未完成报账 case，并且输入看起来像在续接流程，则直接走 EXPENSE 分支。
        if (request != null && request.input() != null) {
            var activeExpense = expenseFlowService.findActiveCase(request.input().sessionId(), request.input().userId());
            if (activeExpense.isPresent() && shouldResumeExpenseFlow(request.input(), activeExpense.get())) {
                // 命中“同一用户的未完成报账 case”且当前输入像是在补参/续问，
                // 则跳过常规路由，直接回到报账图继续 interrupt/resume。
                log.info("[AgentOrchestrator] 命中未完成报账 case，直接续跑 runId={} caseId={} status={} inputSessionId={} caseSessionId={}",
                        runId, activeExpense.get().getCaseId(), activeExpense.get().getStatus(),
                        request.input().sessionId(), activeExpense.get().getSessionId());
                steps.add(ReAct.thought("ROUTER", "检测到该会话存在未完成的报账 case，跳过路由直接继续推进", Map.of(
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
                   AgentOutput out = expenseAgent.start(runId, request.input(), 0.9, route.requiredSlots(), steps, maxSteps);
                return buildAndStore(runId, request, route, out, steps);
            }
        }

        // 1) Router 决策
        steps.add(ReAct.thought("ROUTER", "分析用户输入并选择意图路由（优先规则，其次 LLM/Embedding 语义分类）", Map.of(
                "runId", runId,
                "sessionId", request.input() == null ? null : request.input().sessionId(),
                "userId", request.input() == null ? null : request.input().userId()
        )));
        steps.add(ReAct.action("ROUTER", "调用 RouterAgentService.route()", Map.of(
                "runId", runId
        )));
        RouteResult route = routerAgentService.route(request.input());
        log.info("[AgentOrchestrator] 路由完成 runId={} intent={} nextAction={} confidence={} reason={} requiredSlots={}",
                runId, route.intent(), route.nextAction(), route.confidence(), route.reason(), route.requiredSlots());
        steps.add(ReAct.observation("ROUTER", "意图识别完成：" + route.intent().name(), Map.of(
                "intent", route.intent().name(),
                "confidence", route.confidence(),
                "reason", route.reason(),
                "nextAction", route.nextAction() == null ? null : route.nextAction().name(),
                "requiredSlots", route.requiredSlots()
        )));

        // 2) ReAct Loop（MVP：通常 1 轮就结束；但我们明确提供 maxSteps/stopReason 以防死循环）
        AgentOutput out = null;
        for (int iteration = 1; iteration <= maxSteps; iteration++) {
            steps.add(ReAct.thought("LOOP", "开始第 " + iteration + " 轮推理/行动/观察", ReAct.loop(iteration, maxSteps, true, null)));

            // 顶层编排：大多数 intent 在第 1 轮就可以结束。
            // 报账分支内部由 ExpenseFlowService 负责 tool-driven 多轮推进与 stopReason。
            out = switch (route.intent()) {
                case GENERAL_QA -> {
                    steps.add(ReAct.thought("RAG", "进入普通问答分支：准备检索知识片段并生成可解释答复（MVP 模板）", Map.of(
                            "knowledgeBaseId", request.input() == null ? null : request.input().knowledgeBaseId()
                    )));
                    steps.add(ReAct.action("RAG", "调用 RagAgentService.answer()（内部会做向量检索；未启用向量库则降级）", Map.of(
                            "topK", 4
                    )));
                    var rag = ragAgentService.answer(new org.sn.platform.ai.internal.dto.RagAnswerRequest(
                            request.input().content(),
                            request.input().sessionId(),
                            request.input().userId(),
                            request.input().knowledgeBaseId(),
                            request.input().traceId()
                    ));
                    steps.add(ReAct.observation("RAG", "RAG 完成：返回答案与溯源", Map.of(
                            "confidence", rag.confidence(),
                            "needHuman", rag.needHuman(),
                            "sourcesCount", rag.sources() == null ? 0 : rag.sources().size()
                    )));
                    List<AgentAction> actions = new ArrayList<>();
                    actions.add(new AgentAction(AgentActionType.ANSWER_WITH_RAG, Map.of()));
                    if (rag.needHuman()) {
                        actions.add(new AgentAction(AgentActionType.CREATE_HUMAN_TICKET, Map.of("reason", "rag_need_human")));
                    }
                    yield new AgentOutput(
                            rag.answer(),
                            rag.sources(),
                            actions,
                            List.of(),
                            rag.needHuman(),
                            rag.followUpSuggestion()
                    );
                }
                case HUMAN_HANDOFF -> humanHandoffAgent.handoff(request.input(), route.confidence(), steps);
                case GROUP_DISCUSSION -> groupAdviceAgent.suggest(request.input(), route.confidence(), steps);
                case EXPENSE_REIMBURSEMENT -> expenseAgent.start(runId, request.input(), route.confidence(), route.requiredSlots(), steps, maxSteps);
            };

            // 顶层循环：用于防死循环与统一 stopReason。具体分支（如报账）内部可以有自己的 tool-driven loop。
            steps.add(ReAct.observation("LOOP", "本轮已得到可返回结果，结束循环", ReAct.loop(iteration, maxSteps, false, "branch_complete")));
            break;
        }

        if (out == null) {
            // 理论上不会发生，兜底防御，避免 null 导致 NPE
            out = new AgentOutput("（MVP）执行失败：未生成结果。", List.of(), List.of(), List.of(), true, "请重试或转人工。");
            steps.add(ReAct.observation("LOOP", "未生成 AgentOutput，触发兜底", ReAct.loop(0, maxSteps, false, "out==null")));
        }

        return buildAndStore(runId, request, route, out, steps);
    }

    private boolean shouldResumeExpenseFlow(org.sn.platform.ai.internal.dto.ChatInput input, org.sn.platform.ai.internal.persistence.ExpenseCaseEntity activeExpense) {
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

    private AgentExecuteResponse buildAndStore(String runId, AgentExecuteRequest request, RouteResult route, AgentOutput out, List<AgentStepLogDto> steps) {
        // 3) 对外统一返回结构
        NextAction nextAction = route.nextAction();
        double confidence = route.confidence();
        if (route.intent() == IntentType.GENERAL_QA) {
            // GENERAL_QA 下，最终置信度更接近 RAG 的检索结果（如果返回了 needHuman 也会更低）
            // 这里简单取 route.confidence 与 out.needHuman 的一个合并策略（后续可更精细）
            confidence = out.needHuman() ? Math.min(confidence, 0.45) : confidence;
        }

        steps.add(ReAct.observation("ORCH", "编排完成：输出最终 message/actions/steps", Map.of(
                "runId", runId,
                "finalIntent", route.intent().name(),
                "actionsCount", out.actions() == null ? 0 : out.actions().size()
        )));

        // 冻结 steps，避免返回后被误修改（例如后续代码又往同一个 List 里 add）。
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
        // MVP：先把 run/step 记录进内存，便于联调与学习验证；后续再切 MySQL 落库。
        try {
            agentRunStore.save(request, response);
        } catch (Exception ignored) {
            log.warn("[AgentOrchestrator] 保存 run 记录失败 runId={} error={}", runId, ignored.getMessage());
        }
        log.info("[AgentOrchestrator] 执行结束 runId={} intent={} nextAction={} confidence={} needHuman={} requiredSlots={} actionsCount={} message={}",
                runId, response.intent(), response.nextAction(), response.confidence(), response.needHuman(),
                response.requiredSlots(), response.actions() == null ? 0 : response.actions().size(), trim(response.message(), 240));
        return response;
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
