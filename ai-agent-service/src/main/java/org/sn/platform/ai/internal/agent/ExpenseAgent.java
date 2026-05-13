package org.sn.platform.ai.internal.agent;

import java.util.List;
import java.util.Map;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.exec.AgentAction;
import org.sn.platform.ai.internal.dto.exec.AgentActionType;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.service.ExpenseFlowService;
import org.sn.platform.ai.internal.trace.ReAct;
import org.springframework.stereotype.Service;

/**
 * 智能报账 Agent（MVP 占位版）：
 * <p>
 * 方案文档要求“状态机 + 持久化”，这里先输出“下一步需要的信息/动作建议”，
 * 网关/后续接口再负责调用 `/internal/expense/continue` 推进状态机。
 */
@Service
public class ExpenseAgent {

    private final ExpenseFlowService expenseFlowService;

    public ExpenseAgent(ExpenseFlowService expenseFlowService) {
        this.expenseFlowService = expenseFlowService;
    }

    public AgentOutput start(String runId, ChatInput input, double confidence, List<String> requiredSlots, List<AgentStepLogDto> steps, int maxSteps) {
        steps.add(ReAct.thought("EXPENSE", "识别为流程型任务：需要按状态机推进并允许补材料/中断恢复", Map.of(
                "confidence", confidence
        )));
        steps.add(ReAct.action("EXPENSE", "进入 ExpenseFlowService.continueFlow()（通过 MCP 工具推进流程状态机）", Map.of(
                "maxSteps", maxSteps
        )));

        ExpenseFlowService.ExpenseResult r = expenseFlowService.continueFlow(runId, input, steps, maxSteps);
        steps.add(ReAct.observation("EXPENSE", "报账流程本次推进完成（可能已结束或等待用户补齐）", Map.of(
                "requiredSlots", r.requiredSlots(),
                "actionsCount", r.actions() == null ? 0 : r.actions().size()
        )));

        List<AgentAction> actions = r.actions();
        List<String> req = r.requiredSlots() == null ? List.of() : r.requiredSlots();
        return new AgentOutput(r.message(), List.of(), null, actions, req, r.needHuman(), r.followUpSuggestion());
    }
}
