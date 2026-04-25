package org.sn.platform.ai.internal.dto;

/**
 * 路由意图类型：Router Agent 用它决定下一步走哪条业务链路。
 */
public enum IntentType {
    /** 普通问答：走 RAG（检索 + 生成 + 溯源）。 */
    GENERAL_QA,
    /** 转人工：创建人工工单并进入顾问接管流程。 */
    HUMAN_HANDOFF,
    /** 讨论组：仅输出“讨论组建议 + 接口预留”，MVP 不真实建群。 */
    GROUP_DISCUSSION,
    /** 智能报账：进入报账状态机（MVP 可先占位，后续接入工具与状态流转）。 */
    EXPENSE_REIMBURSEMENT
}
