package org.sn.platform.ai.internal.dto;
import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;
import java.util.Map;

/**
 * 统一的聊天输入模型（方案文档 7.2 的 ChatInput）。
 * <p>
 * 说明：chat-gateway-server 会把前端所有输入归一化成这个结构，再发送给 ai-agent-service 做意图识别/编排。
 */
public record ChatInput(
        /** 输入类型：text / file / url / video_url（MVP 目前主要用 text）。 */
        @NotBlank String inputType,
        /** 归一化后的文本内容（Router/RAG 主要分析这段）。 */
        @NotBlank String content,
        /** 会话 ID：用于把多轮对话串起来（MVP 可先由网关生成）。 */
        String conversationId,
        /** 用户 ID：后续可用于画像、权限、检索过滤等。 */
        String userId,
        /** 知识库 ID：用于限定检索范围（MVP 先保留字段）。 */
        String knowledgeBaseId,
        /** 链路追踪 ID：用于日志关联与问题排查。 */
        String traceId,
        /** 前端结构化补参（例如 WebSocket 表单回填 amount/invoice）。 */
        Map<String, Object> slotValues,
        /** 是否强制转人工：前端按钮/显式指令触发时可置为 true。 */
        boolean forceHuman
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
