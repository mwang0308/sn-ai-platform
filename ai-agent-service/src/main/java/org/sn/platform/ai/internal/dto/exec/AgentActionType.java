package org.sn.platform.ai.internal.dto.exec;

/**
 * Agent 编排层输出的“动作类型”。
 * <p>
 * 说明：ai-agent-service 只做决策与编排建议，不直接写关键业务数据。
 * 真正的业务动作（创建工单、推进报账状态机等）由网关或业务服务执行。
 */
public enum AgentActionType {
    /** 无动作，仅返回答案/提示。 */
    NONE,
    /** 建议创建人工工单（转人工）。 */
    CREATE_HUMAN_TICKET,
    /** 建议走 RAG 回答。 */
    ANSWER_WITH_RAG,
    /** 建议输出讨论组建议（MVP 不真实建群）。 */
    SUGGEST_GROUP_DISCUSSION,
    /** 建议启动报账流程（进入状态机/工作流）。 */
    START_EXPENSE_FLOW,
    /** 建议追问澄清（补齐 requiredSlots）。 */
    ASK_CLARIFYING_QUESTION
}

