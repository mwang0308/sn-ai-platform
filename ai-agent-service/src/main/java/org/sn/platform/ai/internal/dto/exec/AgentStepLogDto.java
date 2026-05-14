package org.sn.platform.ai.internal.dto.exec;

import java.io.Serializable;
import java.time.Instant;
import java.util.Map;

/**
 * Agent 执行步骤日志（MVP：仅用于可解释性与联调）。
 * <p>
 * 后续如果落库，可映射到方案文档的 agent_step_log / agent_tool_call_log。
 */
public record AgentStepLogDto(
        /** 步骤名：ROUTER/RAG/GROUP/EXPENSE/HUMAN 等。 */
        String step,
        /** 步骤说明：用于前端/日志展示。 */
        String message,
        /** 时间戳。 */
        Instant ts,
        /** 附加数据（可选）。 */
        Map<String, Object> data
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
