package org.sn.platform.ai.internal.dto.exec;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import org.sn.platform.ai.internal.dto.IntentType;
import org.sn.platform.ai.internal.dto.NextAction;
import org.sn.platform.ai.internal.dto.RagSource;

/**
 * Agent 执行响应：给网关的“最终决策 + 结果 + 动作建议”。
 */
public record AgentExecuteResponse(
        /** 本次执行的 runId（MVP 先用 UUID，后续可落库）。 */
        String runId,
        /** 最终意图。 */
        IntentType intent,
        /** 建议下一步动作。 */
        NextAction nextAction,
        /** 置信度（0~1）。 */
        double confidence,
        /** 最终回复文本（AI/系统提示/建议）。 */
        String message,
        /** RAG 溯源（可选）。 */
        List<RagSource> sources,
        /** 回答模式：KB_HIT / KB_MISS_LLM_FALLBACK / LLM_ONLY（仅普通问答时有值）。 */
        String answerMode,
        /** 是否建议转人工（可选，RAG 置信度不足时）。 */
        boolean needHuman,
        /** 建议追问/下一步提示（可选）。 */
        String followUpSuggestion,
        /** requiredSlots：用于引导用户补齐信息（可选）。 */
        List<String> requiredSlots,
        /** 动作建议列表：由网关执行关键动作。 */
        List<AgentAction> actions,
        /** 结构化交互负载：例如缺参表单定义。 */
        Map<String, Object> interaction,
        /** 执行步骤日志：用于联调与可解释展示。 */
        List<AgentStepLogDto> steps
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
