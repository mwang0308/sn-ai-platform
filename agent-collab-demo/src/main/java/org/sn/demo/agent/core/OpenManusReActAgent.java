package org.sn.demo.agent.core;

import java.util.Map;
import org.sn.demo.agent.model.AgentDecision;
import org.sn.demo.agent.model.AgentStep;
import org.sn.demo.agent.model.Observation;
import org.sn.demo.agent.support.AgentLog;

/**
 * ReAct 智能体父类。
 *
 * ReAct 的核心就是三段：
 * 1. Decision/Thought：模型先思考并决定下一步。
 * 2. Action：如果还需要信息，就执行一个动作，通常是调用工具。
 * 3. Observation：拿到工具结果，把结果放回记忆区，进入下一轮循环。
 */
public abstract class OpenManusReActAgent extends OpenManusBaseAgent {

    protected OpenManusReActAgent(String name, int maxSteps) {
        super(name, maxSteps);
    }

    @Override
    protected final String step(String task) {
        // Decision：让大模型判断本轮是继续行动，还是已经可以结束。
        AgentDecision decision = think(task);
        AgentLog.info("决策 Decision=" + safe(decision.decision()) + "；思考 Thought=" + safe(decision.thought()));

        if ("FINISH".equalsIgnoreCase(decision.decision())) {
            state = AgentState.FINISHED;
            AgentLog.info("模型判断信息已经足够，准备输出最终答案");
            return safe(decision.finalAnswer()).isBlank() ? "模型选择结束，但没有给出 finalAnswer。" : decision.finalAnswer();
        }

        if (!"ACT".equalsIgnoreCase(decision.decision())) {
            String observation = "模型返回未知 decision: " + safe(decision.decision());
            memory.add(AgentStep.error(currentStep, observation));
            return observation;
        }

        // Action + Observation：执行工具，并拿到工具返回结果。
        Observation observation = act(decision);
        memory.add(new AgentStep(
                currentStep,
                safe(decision.thought()),
                safe(decision.toolName()),
                decision.toolInput() == null ? Map.of() : decision.toolInput(),
                observation.content()));

        AgentLog.info("行动 Action=调用工具【" + safe(decision.toolName()) + "】；入参="
                + (decision.toolInput() == null ? "{}" : decision.toolInput()));
        AgentLog.info("观察 Observation=工具返回：" + observation.content());
        return observation.content();
    }

    /**
     * 思考/决策：通常会调用大模型，让模型输出 ACT 或 FINISH。
     */
    protected abstract AgentDecision think(String task);

    /**
     * 行动：通常是把模型选出来的工具名和参数交给工具集合执行。
     */
    protected abstract Observation act(AgentDecision decision);

    /**
     * 把历史步骤整理成提示词，下一轮发给模型，让模型知道之前发生了什么。
     */
    protected String scratchpad() {
        if (memory.isEmpty()) {
            return "(empty)";
        }
        StringBuilder sb = new StringBuilder();
        for (AgentStep step : memory) {
            sb.append(step.toPromptBlock()).append("\n");
        }
        return sb.toString();
    }

    protected static String safe(String value) {
        return value == null ? "" : value;
    }
}
