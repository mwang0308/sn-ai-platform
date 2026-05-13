package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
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
    private static final Pattern AMOUNT_ONLY_PATTERN = Pattern.compile("^[0-9]+(?:\\.[0-9]{1,2})?$");
    private static final Pattern COST_CENTER_PATTERN = Pattern.compile("(?i)\\bcc\\s*[-_]?[a-z0-9]+\\b");
    private static final Set<String> EXPENSE_RESUME_PHRASES = Set.of("继续", "接着", "上次", "刚才", "上一笔", "上一个");
    private static final Set<String> EXPENSE_TERMS = Set.of("报账", "报销", "发票", "成本中心", "影像", "金额", "费用", "报销单");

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
        return route(input, IntentDecisionContext.empty());
    }

    public RouteResult route(ChatInput input, IntentDecisionContext context) {
        IntentDecisionContext decisionContext = context == null ? IntentDecisionContext.empty() : context;
        log.info("[RouterAgent] 开始路由 conversationId={} userId={} knowledgeBaseId={} forceHuman={} content={}",
                input == null ? null : input.conversationId(), input == null ? null : input.userId(),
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

        RouteResult expenseContinuation = routeActiveExpense(input, decisionContext, text);
        if (expenseContinuation != null) {
            return expenseContinuation;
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
                var r = c.classify(enrichInput(input, decisionContext));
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

    private RouteResult routeActiveExpense(ChatInput input, IntentDecisionContext context, String text) {
        // 前提：只有“确实存在未完成报账 case”时，才值得做“是否继续报账”的补偿判断。
        // 如果当前上下文里压根没有 activeExpense，就交回主路由继续走后面的分类逻辑。
        if (input == null || !context.hasActiveExpense()) {
            return null;
        }
        // 当前消息如果明显是在说“拉群/讨论组”，说明用户已经切到别的任务了，
        // 不应该因为历史上有报账 case 就强行续跑报账。
        if (containsAny(text, "讨论组", "拉群", "建群", "群聊", "开个群", "建个群")) {
            return null;
        }

        // score：综合分，当前输入 + 最近会话历史 + 长期记忆都会参与累计。
        // currentSignalScore：当前这条消息本身的分数，只看“这一轮输入有没有继续报账的直接证据”。
        // 之所以保留两个分数，是为了避免“历史像报账，但当前消息已经换话题”时发生误判。
        int score = 0;
        int currentSignalScore = 0;

        // 同一 conversationId 下存在未完成报账 case，本身就是一个较强上下文信号。
        // 但它不是“当前消息内容”的证据，所以只加总分，不加 currentSignalScore。
        if (Boolean.TRUE.equals(context.expenseSignals().get("sameSession"))) {
            score += 2;
        }
        // 如果前端已经回传了结构化槽位，通常就是在补表单字段，属于非常强的续跑信号。
        if (Boolean.TRUE.equals(context.expenseSignals().get("hasSlotValues"))) {
            score += 3;
            currentSignalScore += 3;
        }
        // form 类型输入和 slotValues 类似，说明这条消息不是普通闲聊，而是在提交流程数据。
        if (Boolean.TRUE.equals(context.expenseSignals().get("formInput"))) {
            score += 3;
            currentSignalScore += 3;
        }
        // “继续/接着/上次/刚才”这类词，本质是在表达“沿着上一轮未完成的事情往下走”。
        if (matchesAnyPhrase(text, EXPENSE_RESUME_PHRASES)) {
            score += 2;
            currentSignalScore += 2;
        }
        // 当前消息里直接出现报账领域词，说明用户仍然处在报账语境里。
        if (matchesAnyPhrase(text, EXPENSE_TERMS)) {
            score += 2;
            currentSignalScore += 2;
        }
        // 用户只发一个数字，常见于“上一轮问金额，这一轮只补金额”的场景。
        if (AMOUNT_ONLY_PATTERN.matcher(text).matches()) {
            score += 2;
            currentSignalScore += 2;
        }
        // 成本中心编码通常也是补报账字段时才会单独发送。
        if (COST_CENTER_PATTERN.matcher(text).find()) {
            score += 2;
            currentSignalScore += 2;
        }

        // 最近会话历史和长期记忆只作为辅助加分：
        // 它们能证明“这个用户近期确实在做报账”，但不能单独代表“当前这条消息仍在继续报账”。
        String historyText = conversationText(context).toLowerCase(Locale.ROOT);
        if (matchesAnyPhrase(historyText, EXPENSE_TERMS)) {
            score += 1;
        }
        if (context.longTermMemory() != null && matchesAnyPhrase(context.longTermMemory().toLowerCase(Locale.ROOT), EXPENSE_TERMS)) {
            score += 1;
        }

        // 两道闸：
        // 1) currentSignalScore == 0：当前消息自己完全没有续跑证据，不能只靠历史强行判成报账；
        // 2) score < 3：整体证据还不够强，宁可交回主路由继续判断。
        if (currentSignalScore == 0 || score < 3) {
            return null;
        }

        // 命中后直接返回“继续报账”的结构化路由结果。
        // 置信度按 score 线性上浮，但封顶 0.95，避免看起来像绝对确定。
        return new RouteResult(
                IntentType.EXPENSE_REIMBURSEMENT,
                Math.min(0.95, 0.65 + score * 0.05),
                "综合当前输入、会话历史、长期记忆和未完成报账 case，判断为继续报账流程。",
                List.of(),
                NextAction.START_EXPENSE_FLOW
        );
    }

    private static ChatInput enrichInput(ChatInput input, IntentDecisionContext context) {
        if (input == null || context == null || (!context.hasActiveExpense()
                && context.recentConversation().isEmpty()
                && (context.longTermMemory() == null || context.longTermMemory().isBlank()))) {
            return input;
        }
        StringBuilder content = new StringBuilder();
        content.append("当前用户输入：").append(input.content() == null ? "" : input.content()).append("\n");
        if (!context.recentConversation().isEmpty()) {
            content.append("会话历史：").append(conversationText(context)).append("\n");
        }
        if (context.longTermMemory() != null && !context.longTermMemory().isBlank()) {
            content.append("长期记忆摘要：").append(context.longTermMemory()).append("\n");
        }
        if (context.activeExpense() != null) {
            content.append("未完成报账：caseId=").append(context.activeExpense().getCaseId())
                    .append(", status=").append(context.activeExpense().getStatus())
                    .append(", amount=").append(context.activeExpense().getClaimedAmount())
                    .append(", costCenter=").append(context.activeExpense().getCostCenter());
        }
        return new ChatInput(
                input.inputType(),
                content.toString(),
                input.conversationId(),
                input.userId(),
                input.knowledgeBaseId(),
                input.traceId(),
                input.slotValues(),
                input.forceHuman()
        );
    }

    private static String conversationText(IntentDecisionContext context) {
        if (context == null || context.recentConversation() == null || context.recentConversation().isEmpty()) {
            return "";
        }
        return context.recentConversation().stream()
                .map(turn -> (turn.role() == null ? "UNKNOWN" : turn.role()) + ":" + (turn.content() == null ? "" : turn.content()))
                .toList()
                .toString();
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

    private static boolean matchesAnyPhrase(String text, Set<String> phrases) {
        if (text == null || text.isBlank() || phrases == null || phrases.isEmpty()) {
            return false;
        }
        return phrases.stream().anyMatch(text::contains);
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
