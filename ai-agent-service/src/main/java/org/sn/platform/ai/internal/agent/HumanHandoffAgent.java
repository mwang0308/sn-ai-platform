package org.sn.platform.ai.internal.agent;

import java.util.List;
import java.util.Map;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.exec.AgentAction;
import org.sn.platform.ai.internal.dto.exec.AgentActionType;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;
import org.sn.platform.ai.internal.trace.ReAct;
import org.springframework.stereotype.Service;

/**
 * 转人工 Agent（MVP）：
 * <p>
 * 只输出“建议转人工”的结果与动作建议，由网关负责创建工单并桥接会话。
 */
@Service
public class HumanHandoffAgent {

    public AgentOutput handoff(ChatInput input, double confidence, List<AgentStepLogDto> steps) {
        steps.add(ReAct.thought("HUMAN", "该问题更适合人工介入（用户诉求/风险/不确定性较高）", Map.of(
                "confidence", confidence
        )));
        steps.add(ReAct.action("HUMAN", "输出 CREATE_HUMAN_TICKET 动作（由网关创建工单并桥接会话）", Map.of()));
        steps.add(ReAct.observation("HUMAN", "已生成转人工建议与动作", Map.of()));
        AgentAction action = new AgentAction(AgentActionType.CREATE_HUMAN_TICKET, Map.of("reason", "router_or_rag_need_human"));
        String message = "已识别为需要人工介入的场景，我建议转人工顾问跟进处理。";
        return new AgentOutput(message, List.of(), null, List.of(action), List.of(), true, "你也可以补充更多背景信息，或直接等待顾问接入。");
    }
}
