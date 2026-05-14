package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.config.RouterLlmProperties;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.IntentType;
import org.sn.platform.ai.internal.dto.NextAction;
import org.sn.platform.ai.internal.dto.RouteResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * 基于 LLM 的结构化意图分类器（OpenAI-compatible）。
 * <p>
 * 触发时机：规则预判之后、Embedding 语义分类之前（更灵活，但更贵、更不稳定）。
 * <p>
 * 输出要求：严格 JSON，便于可控解析。
 */
@Service
@Order(0)
@ConditionalOnProperty(prefix = "sn.agent.router.llm", name = "enabled", havingValue = "true")
public class LlmIntentClassifier implements SemanticIntentClassifier {

    private static final Logger log = LoggerFactory.getLogger(LlmIntentClassifier.class);

    private final RouterLlmProperties props;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public LlmIntentClassifier(RouterLlmProperties props, RestClient.Builder builder, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        // 这里不在构造器里强校验 api-key/base-url，避免启动即失败；分类时再降级 empty。
        this.restClient = builder
                .baseUrl(StringUtils.hasText(props.getBaseUrl()) ? props.getBaseUrl().trim() : "")
                .build();
    }

    @Override
    public Optional<RouteResult> classify(ChatInput input) {
        if (!props.isEnabled()) {
            return Optional.empty();
        }
        if (!StringUtils.hasText(props.getBaseUrl()) || !StringUtils.hasText(props.getApiKey())) {
            return Optional.empty();
        }

        String text = input.content() == null ? "" : input.content().trim();
        if (text.isBlank()) {
            return Optional.empty();
        }

        // 强制转人工由规则层处理，这里不再重复。
        if (input.forceHuman()) {
            return Optional.empty();
        }

        try {
            ChatCompletionsResponse resp = restClient.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.getApiKey().trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(new ChatCompletionsRequest(
                            props.getModel(),
                            List.of(
                                    new Message("system", systemPrompt()),
                                    new Message("user", userPrompt(text))
                            ),
                            0.0,
                            // 这里控制输出更确定，避免“发挥”
                            256
                    ))
                    .retrieve()
                    .body(ChatCompletionsResponse.class);

            String content = extractFirstText(resp);
            if (!StringUtils.hasText(content)) {
                return Optional.empty();
            }

            LlmRoute out = objectMapper.readValue(content, LlmRoute.class);
            IntentType intent = safeIntent(out.intent());
            double confidence = clamp01(out.confidence());
            if (intent == null || confidence < props.getMinConfidence()) {
                return Optional.empty();
            }

            return Optional.of(toRouteResult(intent, confidence, "LLM structured classification: " + safeReason(out.reason()), text));
        } catch (Exception ex) {
            log.warn("[LlmIntentClassifier] LLM 意图分类失败 conversationId={} userId={} error={}",
                    input.conversationId(), input.userId(), ex.getMessage(), ex);
            return Optional.empty();
        }
    }

    private static String systemPrompt() {
        return """
                你是一个“企业级智能客服系统”的 Router Agent 分类器。
                你的任务：根据用户输入，把意图分类为以下四选一：
                - GENERAL_QA（普通问答/知识库/制度解释）
                - HUMAN_HANDOFF（转人工/找客服/需要人工介入）
                - GROUP_DISCUSSION（拉群/建群/需要讨论组推进）
                - EXPENSE_REIMBURSEMENT（报账/报销/发票/费用流程）

                你必须只输出 JSON，不要输出任何多余文字。
                JSON schema：
                {
                  "intent": "GENERAL_QA|HUMAN_HANDOFF|GROUP_DISCUSSION|EXPENSE_REIMBURSEMENT",
                  "confidence": 0.0-1.0,
                  "reason": "一句话理由",
                  "requiredSlots": ["..."] // 可选
                }
                """;
    }

    private static String userPrompt(String text) {
        return """
                用户输入：
                %s
                """.formatted(text);
    }

    private static String extractFirstText(ChatCompletionsResponse resp) {
        if (resp == null || resp.choices == null || resp.choices.isEmpty()) {
            return null;
        }
        Choice c = resp.choices.getFirst();
        if (c == null || c.message == null) {
            return null;
        }
        return c.message.content;
    }

    private static IntentType safeIntent(String intent) {
        if (!StringUtils.hasText(intent)) {
            return null;
        }
        try {
            return IntentType.valueOf(intent.trim().toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            log.debug("[LlmIntentClassifier] intent 枚举解析失败 intent={}", intent, ex);
            return null;
        }
    }

    private static String safeReason(String reason) {
        if (!StringUtils.hasText(reason)) {
            return "-";
        }
        String r = reason.trim();
        return r.length() > 120 ? r.substring(0, 120) + "..." : r;
    }

    private static double clamp01(double v) {
        if (v < 0.0) return 0.0;
        if (v > 1.0) return 1.0;
        return v;
    }

    private static RouteResult toRouteResult(IntentType intent, double confidence, String reason, String text) {
        return switch (intent) {
            case HUMAN_HANDOFF ->
                    new RouteResult(IntentType.HUMAN_HANDOFF, confidence, reason, List.of(), NextAction.CREATE_HUMAN_TICKET);
            case GROUP_DISCUSSION ->
                    new RouteResult(IntentType.GROUP_DISCUSSION, confidence, reason, List.of("topic"), NextAction.SUGGEST_GROUP_DISCUSSION);
            case EXPENSE_REIMBURSEMENT -> {
                // requiredSlots 这里保持与 RouterAgentService/EmbeddingIntentClassifier 一致的简单策略
                List<String> required = (text.contains("发票") && text.contains("金额")) ? List.of() : List.of("invoice", "amount");
                yield new RouteResult(IntentType.EXPENSE_REIMBURSEMENT, confidence, reason, required, NextAction.START_EXPENSE_FLOW);
            }
            case GENERAL_QA ->
                    new RouteResult(IntentType.GENERAL_QA, confidence, reason, List.of(), NextAction.ANSWER_WITH_RAG);
        };
    }

    // --- OpenAI-compatible minimal DTOs ---

    private record ChatCompletionsRequest(
            String model,
            List<Message> messages,
            double temperature,
            @JsonProperty("max_tokens") int maxTokens
    ) {
    }

    private record Message(String role, String content) {
    }

    private static class ChatCompletionsResponse {
        public List<Choice> choices;
    }

    private static class Choice {
        public Message message;
    }

    private record LlmRoute(
            String intent,
            double confidence,
            String reason,
            List<String> requiredSlots
    ) {
    }
}
