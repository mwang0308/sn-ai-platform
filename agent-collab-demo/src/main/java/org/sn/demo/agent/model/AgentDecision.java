package org.sn.demo.agent.model;

import java.util.Map;

/**
 * 大模型每一轮的决策结果。
 *
 * decision=ACT 表示继续调用工具。
 * decision=FINISH 表示任务完成，直接输出 finalAnswer。
 */
public record AgentDecision(
        String decision,
        String thought,
        String toolName,
        Map<String, Object> toolInput,
        String finalAnswer) {}
