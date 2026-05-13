package org.sn.platform.chat.gateway.ws;
import java.util.Map;

/**
 * WebSocket 入站消息（前端/顾问发给网关）。
 * <p>
 * 协议约定：
 * REGISTER：用于绑定 conversationId/role；
 * CHAT：用于发送聊天内容，网关会根据会话状态决定走 Agent 还是走桥接。
 */
public record WsInboundMessage(
        /** 消息类型：REGISTER/CHAT/... */
        WsMessageType type,
        /** 会话 ID：REGISTER/CHAT 都可携带，MVP 允许为空（由服务端生成）。 */
        String conversationId,
        /** 角色：USER/ADVISOR（REGISTER 时必填）。 */
        WsRole role,
        /** 用户 ID（用户侧 REGISTER 时使用）。 */
        String userId,
        /** 顾问姓名（顾问侧 REGISTER 时使用）。 */
        String advisorName,
        /** 知识库 ID（走 Agent/RAG 时使用）。 */
        String knowledgeBaseId,
        /** 链路追踪 ID。 */
        String traceId,
        /** 聊天内容（CHAT 时必填）。 */
        String content,
        /** 前端结构化补参（SLOT_SUBMIT 时使用）。 */
        Map<String, Object> slotValues,
        /** 是否强制转人工（用户侧点击转人工按钮时）。 */
        boolean forceHuman
) {
}
