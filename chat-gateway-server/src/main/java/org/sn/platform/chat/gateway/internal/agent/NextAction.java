package org.sn.platform.chat.gateway.internal.agent;

/**
 * Router Agent 建议的“下一步动作”。
 * <p>
 * 网关可以用它做更明确的编排（例如：先澄清再继续），MVP 先保留字段以便扩展。
 */
public enum NextAction {
    /** 走 RAG 返回答案。 */
    ANSWER_WITH_RAG,
    /** 追问澄清。 */
    ASK_CLARIFYING_QUESTION,
    /** 创建人工工单。 */
    CREATE_HUMAN_TICKET,
    /** 输出讨论组建议。 */
    SUGGEST_GROUP_DISCUSSION,
    /** 启动报账流程。 */
    START_EXPENSE_FLOW
}
