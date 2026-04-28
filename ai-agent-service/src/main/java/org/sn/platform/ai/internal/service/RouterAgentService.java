package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.IntentType;
import org.sn.platform.ai.internal.dto.NextAction;
import org.sn.platform.ai.internal.dto.RouteResult;
import org.springframework.stereotype.Service;

@Service
public class RouterAgentService {

    private static final Logger log = LoggerFactory.getLogger(RouterAgentService.class);

    /**
     * 语义分类器链：可插拔（Embedding/LLM 等）。
     * <p>
     * 依赖设计：RouterAgentService 不强依赖具体实现；没有分类器时自动降级为 GENERAL_QA。
     */
    private final List<SemanticIntentClassifier> classifiers;

    public RouterAgentService(List<SemanticIntentClassifier> classifiers) {
        // Spring 会按 @Order 注解排序；这里再做一次稳定排序，避免因容器差异导致顺序不确定。
        this.classifiers = classifiers == null ? List.of() : classifiers.stream()
                .sorted(Comparator.comparingInt(this::orderOf))
                .toList();
    }

    public RouteResult route(ChatInput input) {
        log.info("[RouterAgent] 开始路由 sessionId={} userId={} knowledgeBaseId={} forceHuman={} content={}",
                input == null ? null : input.sessionId(), input == null ? null : input.userId(),
                input == null ? null : input.knowledgeBaseId(), input != null && input.forceHuman(),
                trim(input == null ? null : input.content(), 200));
        // 第一段：规则预判（方案文档 7.4）
        // 关键路径（转人工/报账/讨论组）不完全交给模型自由发挥，先用规则兜底。
        if (input.forceHuman()) {
            return new RouteResult(
                    IntentType.HUMAN_HANDOFF,
                    0.95,
                    "User explicitly requested human handoff.",
                    List.of(),
                    NextAction.CREATE_HUMAN_TICKET
            );
        }

        String text = normalize(input.content());

        if (containsAny(text, "转人工", "人工", "客服", "人工客服", "我要找人", "我要人工")) {
            return new RouteResult(
                    IntentType.HUMAN_HANDOFF,
                    0.9,
                    "Matched human handoff keywords.",
                    List.of(),
                    NextAction.CREATE_HUMAN_TICKET
            );
        }

        if (containsAny(text, "报账", "报销", "发票", "差旅", "费用报销", "费用", "报销单")) {
            List<String> requiredSlots = new ArrayList<>();
            if (!containsAny(text, "发票", "金额")) {
                // requiredSlots：用于提示前端或上层 Agent 追问补齐关键信息（方案文档 7.3）。
                requiredSlots.add("invoice");
                requiredSlots.add("amount");
            }
            return new RouteResult(
                    IntentType.EXPENSE_REIMBURSEMENT,
                    0.85,
                    "Matched expense keywords.",
                    requiredSlots,
                    NextAction.START_EXPENSE_FLOW
            );
        }

        if (containsAny(text, "讨论组", "拉群", "建群", "群聊", "开个群", "建个群")) {
            return new RouteResult(
                    IntentType.GROUP_DISCUSSION,
                    0.85,
                    "Matched group discussion keywords.",
                    List.of("topic"),
                    NextAction.SUGGEST_GROUP_DISCUSSION
            );
        }

        // 第二段：语义分类（优先 LLM 结构化分类，其次 Embedding 相似度分类）。
        // 任意分类器给出结果就直接采信；都不命中则兜底 GENERAL_QA。
        for (SemanticIntentClassifier c : classifiers) {
            try {
                var r = c.classify(input);
                if (r.isPresent()) {
                    log.info("[RouterAgent] 分类器命中 classifier={} intent={} confidence={} reason={}",
                            c.getClass().getSimpleName(), r.get().intent(), r.get().confidence(), r.get().reason());
                    return r.get();
                }
            } catch (Exception ignored) {
                log.warn("[RouterAgent] 分类器执行失败 classifier={} error={}", c.getClass().getSimpleName(), ignored.getMessage());
            }
        }

        // 兜底：默认走 GENERAL_QA，进入 RAG 链路。
        return new RouteResult(
                IntentType.GENERAL_QA,
                0.6,
                "Default to GENERAL_QA in MVP (no LLM classifier enabled).",
                List.of(),
                NextAction.ANSWER_WITH_RAG
        );
    }

    private int orderOf(SemanticIntentClassifier c) {
        // 兜底：如果没有 @Order 注解则排在后面。
        org.springframework.core.annotation.Order order = c.getClass().getAnnotation(org.springframework.core.annotation.Order.class);
        return order == null ? 1000 : order.value();
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String text, String... needles) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String needle : needles) {
            if (needle == null || needle.isBlank()) {
                continue;
            }
            if (text.contains(needle.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }
}
