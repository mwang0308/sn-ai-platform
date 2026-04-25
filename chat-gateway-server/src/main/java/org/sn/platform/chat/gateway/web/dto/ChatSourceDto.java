package org.sn.platform.chat.gateway.web.dto;

/**
 * 前端展示用的溯源条目（从 RAG sources 映射而来）。
 */
public record ChatSourceDto(
        /** 来源名称。 */
        String sourceName,
        /** 命中片段文本。 */
        String chunkText,
        /** 页码（如 PDF）。 */
        Integer pageNo
) {
}
