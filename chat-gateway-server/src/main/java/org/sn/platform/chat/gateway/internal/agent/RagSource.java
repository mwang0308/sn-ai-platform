package org.sn.platform.chat.gateway.internal.agent;

/**
 * RAG 溯源条目（网关侧 DTO）。
 */
public record RagSource(
        /** 来源名称：文档名/网页标题等。 */
        String sourceName,
        /** 命中片段文本。 */
        String chunkText,
        /** 目录 ID。 */
        String directoryId,
        /** 文档 ID。 */
        String documentId,
        /** 页码。 */
        Integer pageNo
) {
}
