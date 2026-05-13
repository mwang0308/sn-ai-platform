package org.sn.platform.chat.gateway.internal.agent;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * 发往 ai-agent-service 的统一聊天输入模型（与 ai-agent-service 内部定义保持一致）。
 * <p>
 * 注意：这里是网关侧的 DTO（避免直接依赖 agent-service 的包结构）。
 */
public record ChatInput(
        /** 输入类型：text / file / url / video_url。 */
        @NotBlank String inputType,
        /** 文本内容。 */
        @NotBlank String content,
        /** 会话 ID。 */
        String conversationId,
        /** 用户 ID。 */
        String userId,
        /** 知识库 ID。 */
        String knowledgeBaseId,
        /** 链路追踪 ID。 */
        String traceId,
        /** 前端结构化补参（例如 WebSocket 表单回填 amount/invoice）。 */
        Map<String, Object> slotValues,
        /** 强制转人工标记。 */
        boolean forceHuman
) {
}
