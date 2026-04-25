package org.sn.platform.chat.gateway.core;

/**
 * 会话状态（MVP 版本：网关内存态）。
 * <p>
 * ACTIVE：默认状态，用户消息走 Agent。
 * WAITING_HUMAN：已创建转人工工单，等待顾问接单接入。
 * IN_HUMAN：顾问已接入，用户消息默认走“桥接转发”，不再走 Agent。
 */
public enum ChatSessionStatus {
    /** 默认状态：走 Agent（路由 + RAG/分支）。 */
    ACTIVE,
    /** 已转人工：等待顾问接单接入。 */
    WAITING_HUMAN,
    /** 顾问已接入：进入实时桥接对话。 */
    IN_HUMAN
}
