package org.sn.platform.chat.gateway.ws;

/**
 * WebSocket 连接角色：同一个 conversationId 下可同时存在 USER 与 ADVISOR 连接。
 */
public enum WsRole {
    /** 用户侧连接。 */
    USER,
    /** 人工顾问侧连接。 */
    ADVISOR
}
