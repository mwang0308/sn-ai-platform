package org.sn.platform.chat.gateway.internal.agent;
import jakarta.validation.constraints.NotBlank;

/**
 * RAG 问答请求（网关侧 DTO）。
 */
public record RagAnswerRequest(
        /** 用户问题。 */
        @NotBlank String question,
        /** 会话 ID。 */
        String conversationId,
        /** 用户 ID。 */
        String userId,
        /** 知识库 ID。 */
        String knowledgeBaseId,
        /** 链路追踪 ID。 */
        String traceId
) {
}
