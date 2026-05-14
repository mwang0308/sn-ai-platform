package org.sn.platform.ai.internal.dto;

import java.io.Serializable;
import java.util.List;

/**
 * Router Agent 的结构化路由结果（方案文档 7.3）。
 * <p>
 * intent：最终意图分类；confidence：置信度；requiredSlots：缺失信息；nextAction：建议执行动作。
 */
public record RouteResult(
        /** 意图分类：普通问答/转人工/讨论组/报账。 */
        IntentType intent,
        /** 置信度：0~1，越高表示越确定。 */
        double confidence,
        /** 决策原因：用于可解释性与调试（MVP 可返回规则命中原因）。 */
        String reason,
        /** 缺失的必填槽位：需要追问用户补齐的信息清单。 */
        List<String> requiredSlots,
        /** 建议的下一步动作：供上层编排执行。 */
        NextAction nextAction
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
