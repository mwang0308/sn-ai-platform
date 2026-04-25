package org.sn.platform.ai.internal.dto;

/**
 * 下一步动作：Router Agent 在给出 intent 的同时，明确建议上层执行什么动作。
 * <p>
 * 说明：MVP 阶段主要用于前后端联调与流程编排；后续可扩展为更细粒度的动作集合。
 */
public enum NextAction {
    /** 进入 RAG 问答流程。 */
    ANSWER_WITH_RAG,
    /** 需要追问澄清（补齐必填槽位 requiredSlots）。 */
    ASK_CLARIFYING_QUESTION,
    /** 创建人工工单（human_ticket）。 */
    CREATE_HUMAN_TICKET,
    /** 输出讨论组建议（主题/角色/专家等），并预留 adapter 接口。 */
    SUGGEST_GROUP_DISCUSSION,
    /** 启动报账流程（进入状态机/工作流）。 */
    START_EXPENSE_FLOW
}
