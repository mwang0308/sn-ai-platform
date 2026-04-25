package org.sn.platform.chat.gateway.internal.agent;

import java.util.List;

/**
 * RAG 问答响应（网关侧 DTO）。
 */
public record RagAnswerResponse(
        /** 回答文本。 */
        String answer,
        /** 溯源列表。 */
        List<RagSource> sources,
        /** 置信度。 */
        double confidence,
        /** 是否建议转人工。 */
        boolean needHuman,
        /** 追问/建议。 */
        String followUpSuggestion
) {
}
