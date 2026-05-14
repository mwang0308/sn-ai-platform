package org.sn.platform.ai.internal.agent;

import java.io.Serializable;
import java.util.List;
import org.sn.platform.ai.internal.dto.RagSource;
import org.sn.platform.ai.internal.dto.exec.AgentAction;

/**
 * 子 Agent 的统一输出（内部类型）。
 * <p>
 * 编排层会把它映射成对外的 AgentExecuteResponse。
 */
public record AgentOutput(
        /** 回复文本。 */
        String message,
        /** 溯源（RAG 时返回）。 */
        List<RagSource> sources,
        /** 回答模式：KB_HIT / KB_MISS_LLM_FALLBACK / LLM_ONLY。 */
        String answerMode,
        /** 动作建议：由网关执行。 */
        List<AgentAction> actions,
        /** requiredSlots：引导用户补齐信息。 */
        List<String> requiredSlots,
        /** 是否建议转人工。 */
        boolean needHuman,
        /** 追问/建议。 */
        String followUpSuggestion
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
