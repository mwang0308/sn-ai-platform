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
 * 讨论组建议 Agent（MVP）：
 * <p>
 * 只输出建议文本 + 预留动作，不真实创建群（方案文档第 10 章）。
 */
@Service
public class GroupAdviceAgent {

    public AgentOutput suggest(ChatInput input, double confidence, List<AgentStepLogDto> steps) {
        String topic = guessTopic(input.content());
        String message = "我建议创建一个讨论组推进：\n"
                + "- 主题：" + topic + "\n"
                + "- 建议角色：业务负责人 + 财务 + 支持同学\n"
                + "（MVP 阶段仅输出建议，不实际建群）";

        steps.add(ReAct.thought("GROUP", "判断该问题需要多方协同推进，适合拉讨论组", Map.of(
                "confidence", confidence
        )));
        steps.add(ReAct.action("GROUP", "提取主题并生成讨论组建议文本（MVP 不真实建群）", Map.of(
                "topic", topic
        )));
        steps.add(ReAct.observation("GROUP", "已输出讨论组建议与动作", Map.of(
                "topic", topic
        )));
        AgentAction action = new AgentAction(AgentActionType.SUGGEST_GROUP_DISCUSSION, Map.of("topic", topic));
        return new AgentOutput(message, List.of(), null, List.of(action), List.of(), false, null);
    }

    private static String guessTopic(String text) {
        if (text == null || text.isBlank()) {
            return "（请补充讨论主题）";
        }
        String t = text.trim();
        return t.length() > 18 ? t.substring(0, 18) + "..." : t;
    }
}
