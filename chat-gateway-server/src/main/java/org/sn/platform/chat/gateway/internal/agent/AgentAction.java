package org.sn.platform.chat.gateway.internal.agent;

import java.util.Map;

/**
 * Agent 动作建议（网关侧 DTO）。
 */
public record AgentAction(
        /** 动作类型。 */
        AgentActionType type,
        /** 动作参数（可选）。 */
        Map<String, Object> payload
) {
}
