package org.sn.platform.chat.gateway.ws;

/**
 * WebSocket 消息类型。
 * <p>
 * REGISTER：绑定 conversationId 与 role。
 * CHAT：聊天消息（用户/顾问发言）。
 * SLOT_SUBMIT：前端提交结构化补参。
 * FORM_REQUEST：服务端要求前端展示补参表单。
 * SYSTEM：系统提示（连接、等待接入、通知等）。
 * ERROR：错误提示。
 */
public enum WsMessageType {
    /** 注册/绑定：把当前 WS 连接加入某个会话（conversationId）并声明角色。 */
    REGISTER,
    /** 聊天消息：用户或顾问的对话内容。 */
    CHAT,
    /** 表单提交：用户回填缺失槽位后继续流程。 */
    SLOT_SUBMIT,
    /** 表单请求：服务端要求前端展示缺失槽位表单。 */
    FORM_REQUEST,
    /** 系统消息：状态提示、通知等。 */
    SYSTEM,
    /** 错误消息：格式/协议错误等。 */
    ERROR
}
