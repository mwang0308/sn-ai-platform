package org.sn.platform.chat.gateway.internal.agent;

import java.util.List;

/**
 * Router Agent 的结构化路由结果（网关侧 DTO）。
 */
public record RouteResult(
        /** 意图类型。 */
        IntentType intent,
        /** 置信度。 */
        double confidence,
        /** 决策原因（规则/分类原因）。 */
        String reason,
        /** 需要补齐的槽位列表。 */
        List<String> requiredSlots,
        /** 建议下一步动作。 */
        NextAction nextAction
) {
}
