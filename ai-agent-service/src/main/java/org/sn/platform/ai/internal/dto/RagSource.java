package org.sn.platform.ai.internal.dto;

import java.io.Serializable;

/**
 * RAG 溯源条目（sources）。
 * <p>
 * 正式版一般来自向量库命中的 chunk payload + MySQL 元数据，用于在前端展示“引用依据”。
 */
public record RagSource(
        /** 来源名称：文档名/网页标题等。 */
        String sourceName,
        /** 命中的知识片段文本（chunkText）。 */
        String chunkText,
        /** 目录 ID（可用于定位知识库目录）。 */
        String directoryId,
        /** 文档 ID（可用于回溯原文）。 */
        String documentId,
        /** 页码（如 PDF）。 */
        Integer pageNo
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
