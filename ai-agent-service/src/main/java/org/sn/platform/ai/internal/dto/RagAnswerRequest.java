package org.sn.platform.ai.internal.dto;
import jakarta.validation.constraints.NotBlank;

/**
 * RAG 问答请求。
 * <p>
 * 由 chat-gateway-server 在 Router 判断为 GENERAL_QA 后发起。
 */
public record RagAnswerRequest(
        /** 用户问题（原始或归一化文本）。 */
        @NotBlank String question,
        /** 会话 ID：用于多轮上下文（MVP 先保留）。 */
        String conversationId,
        /** 用户 ID：用于个性化/过滤（MVP 先保留）。 */
        String userId,
        /** 知识库 ID：用于限定检索范围（MVP 先保留）。 */
        String knowledgeBaseId,
        /** 链路追踪 ID。 */
        String traceId
) {
}
