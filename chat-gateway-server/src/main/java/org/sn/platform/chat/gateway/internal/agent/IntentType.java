package org.sn.platform.chat.gateway.internal.agent;

/**
 * 路由意图类型：由 ai-agent-service 返回，网关据此决定 RAG、转人工、讨论组建议、报账等分支。
 */
public enum IntentType {
    /** 普通问答：走 RAG。 */
    GENERAL_QA,
    /** 转人工：创建工单并进入顾问接管。 */
    HUMAN_HANDOFF,
    /** 讨论组：MVP 仅建议，不建群。 */
    GROUP_DISCUSSION,
    /** 报账：进入报账状态机（MVP 可占位）。 */
    EXPENSE_REIMBURSEMENT
}
