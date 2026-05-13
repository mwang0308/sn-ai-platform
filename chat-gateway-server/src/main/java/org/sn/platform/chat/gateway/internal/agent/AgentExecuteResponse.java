package org.sn.platform.chat.gateway.internal.agent;

import java.util.List;
import java.util.Map;

/**
 * 多 Agent 编排执行响应（网关侧 DTO）。
 * <p>
 * 网关依据 actions 决定是否创建工单、是否桥接等关键动作。
 */
public record AgentExecuteResponse(
        /** 本次执行 runId（用于链路追踪/调试）。 */
        String runId,
        /** 最终意图。 */
        IntentType intent,
        /** 建议下一步动作。 */
        NextAction nextAction,
        /** 置信度（0~1）。 */
        double confidence,
        /** 回复文本（AI/系统提示/建议）。 */
        String message,
        /** RAG 溯源列表（可选）。 */
        List<RagSource> sources,
        /** 回答模式：KB_HIT / KB_MISS_LLM_FALLBACK / LLM_ONLY（仅普通问答时有值）。 */
        String answerMode,
        /** 是否建议转人工（可选）。 */
        boolean needHuman,
        /** 追问/建议（可选）。 */
        String followUpSuggestion,
        /** 缺失槽位（报账/澄清时使用）。 */
        List<String> requiredSlots,
        /** 动作建议列表：由网关执行关键动作。 */
        List<AgentAction> actions,
        /** 结构化交互负载：例如缺参表单定义。 */
        Map<String, Object> interaction,
        /** 执行步骤日志：便于联调与可解释展示。 */
        List<AgentStepLogDto> steps
) {
}
