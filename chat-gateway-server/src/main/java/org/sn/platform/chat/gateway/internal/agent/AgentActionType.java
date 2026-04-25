package org.sn.platform.chat.gateway.internal.agent;

/**
 * Agent 编排层输出的动作类型（网关侧 DTO）。
 */
public enum AgentActionType {
    NONE,
    CREATE_HUMAN_TICKET,
    ANSWER_WITH_RAG,
    SUGGEST_GROUP_DISCUSSION,
    START_EXPENSE_FLOW,
    ASK_CLARIFYING_QUESTION
}

