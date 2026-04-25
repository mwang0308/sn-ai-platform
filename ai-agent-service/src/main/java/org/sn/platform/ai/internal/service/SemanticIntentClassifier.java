package org.sn.platform.ai.internal.service;

import java.util.Optional;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.RouteResult;

/**
 * 语义意图分类器（可插拔）。
 * <p>
 * 设计目的：把“路由判断”从 RouterAgentService 中拆出来，便于替换实现：
 * - Embedding 相似度分类（成本低、稳定）
 * - LLM 结构化分类（灵活，但成本/不确定性更高）
 */
public interface SemanticIntentClassifier {

    /**
     * 根据输入做语义分类，能判定就返回 RouteResult；不能判定返回 empty 让上层走兜底逻辑。
     */
    Optional<RouteResult> classify(ChatInput input);
}

