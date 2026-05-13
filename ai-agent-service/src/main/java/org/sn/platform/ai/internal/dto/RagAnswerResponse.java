package org.sn.platform.ai.internal.dto;

import java.util.List;

/**
 * RAG 问答响应（方案文档 8.4 建议结构）。
 */
public record RagAnswerResponse(
        /** 最终回答文本。 */
        String answer,
        /** 溯源列表：命中的依据片段。 */
        List<RagSource> sources,
        /** 回答模式：KB_HIT / KB_MISS_LLM_FALLBACK / LLM_ONLY。 */
        String answerMode,
        /** 置信度：0~1。 */
        double confidence,
        /** 是否建议转人工：召回不足/不确定时置为 true。 */
        boolean needHuman,
        /** 追问/建议：提示用户补充信息或下一步。 */
        String followUpSuggestion
) {
}
