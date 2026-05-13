package org.sn.platform.chat.gateway.web.dto;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * 前端调用网关的发送消息请求（REST）。
 * <p>
 * WebSocket 模式下也会走同一套编排逻辑，只是输入来自 WS。
 */
public record ChatSendRequest(
        /** 会话 ID：为空则由网关生成。 */
        String conversationId,
        /** 用户 ID。 */
        @NotBlank String userId,
        /** 知识库 ID：用于限定检索范围（MVP 先保留）。 */
        String knowledgeBaseId,
        /** 链路追踪 ID。 */
        String traceId,
        /** 输入类型：text / file / url / video_url。 */
        @NotBlank String inputType,
        /** 输入内容。 */
        String content,
        /** 前端结构化补参（例如金额、发票说明）。 */
        Map<String, Object> slotValues,
        /** 是否强制转人工。 */
        boolean forceHuman
) {
}
