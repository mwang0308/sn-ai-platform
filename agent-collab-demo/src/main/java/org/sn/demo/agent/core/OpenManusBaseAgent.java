package org.sn.demo.agent.core;

import java.util.ArrayList;
import java.util.List;
import org.sn.demo.agent.model.AgentStep;
import org.sn.demo.agent.support.AgentLog;

/**
 * 智能体最基础的父类，对应 OpenManus 里的 BaseAgent 思想。
 *
 * 它只负责一件事：控制 Agent Loop。
 * 具体每一步做什么，由子类实现 step(task)。
 */
public abstract class OpenManusBaseAgent {

    /** 智能体名称，只用于日志展示。 */
    protected final String name;

    /** 最大循环步数，防止模型一直行动不结束。 */
    protected final int maxSteps;

    /** 当前执行到第几步。 */
    protected int currentStep;

    /** 当前智能体状态：空闲、运行中、完成、失败。 */
    protected AgentState state = AgentState.IDLE;

    /** 记忆区，也可以理解为 ReAct 里的 scratchpad，保存每轮行动和观察。 */
    protected final List<AgentStep> memory = new ArrayList<>();

    protected OpenManusBaseAgent(String name, int maxSteps) {
        this.name = name;
        this.maxSteps = maxSteps;
    }

    public final String run(String task) {
        this.state = AgentState.RUNNING;
        this.currentStep = 0;
        this.memory.clear();

        AgentLog.info("智能体【" + name + "】开始执行 Agent Loop");
        while (state == AgentState.RUNNING && currentStep < maxSteps) {
            currentStep++;
            AgentLog.info("智能体【" + name + "】进入第 " + currentStep + " / " + maxSteps + " 轮循环");
            String result = step(task);
            if (state == AgentState.FINISHED) {
                AgentLog.info("智能体【" + name + "】已完成任务，退出循环");
                return result;
            }
        }

        if (state != AgentState.FINISHED) {
            state = AgentState.FAILED;
            AgentLog.info("智能体【" + name + "】达到最大步数，任务未正常收敛");
            return onMaxSteps(task);
        }
        return "";
    }

    /**
     * 每一轮循环具体做什么，由 ReAct 子类定义。
     */
    protected abstract String step(String task);

    protected String onMaxSteps(String task) {
        String lastObservation = memory.isEmpty() ? "(none)" : memory.get(memory.size() - 1).observation();
        return "达到最大循环步数，任务未正常收敛。\n用户目标：" + task + "\n最后观察：\n" + lastObservation;
    }
}
