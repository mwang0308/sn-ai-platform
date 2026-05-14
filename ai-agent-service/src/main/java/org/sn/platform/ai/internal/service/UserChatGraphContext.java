package org.sn.platform.ai.internal.service;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import org.sn.platform.ai.internal.agent.AgentOutput;
import org.sn.platform.ai.internal.dto.RouteResult;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.persistence.ExpenseCaseEntity;

/**
 * 用户聊天 LangGraph 顶层图的上下文对象。
 * <p>
 * 图里的每个节点都只读写这个对象，避免在节点之间散落大量 Map key。
 * 后面如果要给 Agent 增加更多状态，例如工具调用结果、长期记忆摘要、
 * 审批状态、风险标签，也优先加到这个对象里。
 */
public class UserChatGraphContext implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 本轮 Agent 执行 ID。
     * <p>
     * 用于串联日志、步骤轨迹、AgentRunStore 记录。当前格式是 RUN-UUID。
     */
    private String runId;

    /**
     * 网关传入的原始执行请求。
     * <p>
     * 里面包含用户输入、conversationId、userId、knowledgeBaseId、traceId、
     * slotValues、forceHuman 等信息。
     */
    private AgentExecuteRequest request;

    /**
     * 顶层 Agent 循环最大步数。
     * <p>
     * 当前大多数分支一轮就结束；保留该字段是为了后续接入多步 ReAct、
     * 多工具调用或更复杂子图时做防死循环保护。
     */
    private int maxSteps;

    /**
     * Agent 执行步骤日志。
     * <p>
     * 每个节点会把“思考、行动、观察”等信息写到这里，最终返回给前端/网关，
     * 用于联调、展示执行轨迹和排查问题。
     */
    private List<AgentStepLogDto> steps = new ArrayList<>();

    /**
     * 当前会话或当前用户下命中的未完成报账 case。
     * <p>
     * 如果该字段不为空，说明本轮输入很可能是在继续报账流程，
     * 顶层图会跳过普通 Router，直接进入 expense 分支。
     */
    private ExpenseCaseEntity activeExpense;

    /**
     * Router 意图判断上下文。
     * <p>
     * 由 prepare_context 节点统一构建，包含当前会话历史、用户长期记忆摘要、
     * 未完成报账 case 及补参信号。Router 只基于这个上下文做综合判断。
     */
    private IntentDecisionContext intentContext = IntentDecisionContext.empty();

    /**
     * Router 节点输出的意图识别结果。
     * <p>
     * 包含 intent、confidence、nextAction、requiredSlots、reason。
     * 后续条件边会根据 intent 决定进入 RAG、报账、转人工或讨论组分支。
     */
    private RouteResult route;

    /**
     * 业务分支输出的统一结果。
     * <p>
     * RAG、报账、转人工、讨论组分支都会产出 AgentOutput，
     * finalize 节点再把它转换成对外的 AgentExecuteResponse。
     */
    private AgentOutput output;

    /**
     * 最终返回给 chat-gateway-server 的响应对象。
     * <p>
     * finalize 节点负责生成该对象；Controller 最终拿这个字段作为接口返回值。
     */
    private AgentExecuteResponse response;

    public UserChatGraphContext() {
    }

    public UserChatGraphContext(String runId, AgentExecuteRequest request, int maxSteps) {
        this.runId = runId;
        this.request = request;
        this.maxSteps = maxSteps;
    }

    public String getRunId() {
        return runId;
    }

    public void setRunId(String runId) {
        this.runId = runId;
    }

    public AgentExecuteRequest getRequest() {
        return request;
    }

    public void setRequest(AgentExecuteRequest request) {
        this.request = request;
    }

    public int getMaxSteps() {
        return maxSteps;
    }

    public void setMaxSteps(int maxSteps) {
        this.maxSteps = maxSteps;
    }

    public List<AgentStepLogDto> getSteps() {
        if (steps == null) {
            steps = new ArrayList<>();
        }
        return steps;
    }

    public void setSteps(List<AgentStepLogDto> steps) {
        this.steps = steps == null ? new ArrayList<>() : steps;
    }

    public ExpenseCaseEntity getActiveExpense() {
        return activeExpense;
    }

    public void setActiveExpense(ExpenseCaseEntity activeExpense) {
        this.activeExpense = activeExpense;
    }

    public IntentDecisionContext getIntentContext() {
        return intentContext == null ? IntentDecisionContext.empty() : intentContext;
    }

    public void setIntentContext(IntentDecisionContext intentContext) {
        this.intentContext = intentContext == null ? IntentDecisionContext.empty() : intentContext;
    }

    public RouteResult getRoute() {
        return route;
    }

    public void setRoute(RouteResult route) {
        this.route = route;
    }

    public AgentOutput getOutput() {
        return output;
    }

    public void setOutput(AgentOutput output) {
        this.output = output;
    }

    public AgentExecuteResponse getResponse() {
        return response;
    }

    public void setResponse(AgentExecuteResponse response) {
        this.response = response;
    }
}
