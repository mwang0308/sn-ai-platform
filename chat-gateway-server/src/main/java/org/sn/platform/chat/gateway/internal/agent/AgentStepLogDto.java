package org.sn.platform.chat.gateway.internal.agent;

import java.time.Instant;
import java.util.Map;

/**
 * Agent 步骤日志（网关侧 DTO）：用于联调与可解释展示。
 */
public record AgentStepLogDto(
        /** 步骤名：ROUTER/RAG/GROUP/EXPENSE/HUMAN 等。 */
        String step,
        /** 步骤说明。 */
        String message,
        /** 时间戳。 */
        Instant ts,
        /** 附加数据（可选）。 */
        Map<String, Object> data
) {
}
