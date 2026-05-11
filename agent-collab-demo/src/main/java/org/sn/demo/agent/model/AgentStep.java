package org.sn.demo.agent.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;

/**
 * 记录一轮 ReAct 过程。
 *
 * 这就是 scratchpad 里的内容：模型思考了什么、调用了什么工具、观察到了什么结果。
 */
public record AgentStep(int step, String thought, String action, Map<String, Object> actionInput, String observation) {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static AgentStep error(int step, String observation) {
        return new AgentStep(step, "决策解析失败", "无", Map.of(), observation);
    }

    public String toPromptBlock() {
        try {
            return "Step " + step
                    + "\nThought: " + thought
                    + "\nAction: " + action
                    + "\nActionInput: " + MAPPER.writeValueAsString(actionInput)
                    + "\nObservation: " + observation
                    + "\n";
        } catch (JsonProcessingException e) {
            return "Step " + step
                    + "\nThought: " + thought
                    + "\nAction: " + action
                    + "\nActionInput: " + actionInput
                    + "\nObservation: " + observation
                    + "\n";
        }
    }
}
