package org.sn.platform.ai.internal.dto.exec;

import java.io.Serializable;
import java.util.Map;

/**
 * Agent 动作建议。
 * <p>
 * payload 用于携带动作需要的补充信息（例如：讨论组主题、报账缺失槽位等）。
 */
public record AgentAction(
        /** 动作类型。 */
        AgentActionType type,
        /** 动作参数（可选）。 */
        Map<String, Object> payload
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
