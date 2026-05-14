package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.config.RagIntentProperties;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * 用小模型判断用户问题应该：
 * 1. 先查知识库（KB_QUERY）
 * 2. 直接走大模型回答（DIRECT_LLM）
 */
@Service
public class RagIntentDecisionService {

    private static final Logger log = LoggerFactory.getLogger(RagIntentDecisionService.class);

    private final RagIntentProperties props;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public RagIntentDecisionService(RagIntentProperties props, RestClient.Builder builder, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.restClient = builder
                .baseUrl(StringUtils.hasText(props.getBaseUrl()) ? props.getBaseUrl().trim() : "")
                .build();
    }

    public QueryMode decide(RagAnswerRequest request) {
        String question = request == null ? null : request.question();
        if (!StringUtils.hasText(question)) {
            return QueryMode.DIRECT_LLM;
        }
        if (looksLikeGeneralChat(question)) {
            return QueryMode.DIRECT_LLM;
        }
        return classifyBySmallModel(question, request).orElseGet(() -> heuristic(question));
    }

    private Optional<QueryMode> classifyBySmallModel(String question, RagAnswerRequest request) {
        if (!props.isEnabled()) {
            return Optional.empty();
        }
        if (!StringUtils.hasText(props.getBaseUrl()) || !StringUtils.hasText(props.getApiKey())) {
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
                                    new Message("user", userPrompt(question, request))
                            ),
                            0.0,
                            256
                    ))
                    .retrieve()
                    .body(ChatCompletionsResponse.class);

            String content = extractFirstText(resp);
            if (!StringUtils.hasText(content)) {
                return Optional.empty();
            }
            DecisionResult result = objectMapper.readValue(content, DecisionResult.class);
            QueryMode mode = safeMode(result.mode());
            if (mode == null || result.confidence() < props.getMinConfidence()) {
                return Optional.empty();
            }
            log.info("[RagIntentDecision] 小模型判定 mode={} confidence={} reason={} question={}",
                    mode, result.confidence(), safeTrim(result.reason(), 120), safeTrim(question, 160));
            return Optional.of(mode);
        } catch (Exception ex) {
            log.warn("[RagIntentDecision] 小模型判定失败，回退启发式 error={} question={}",
                    ex.getMessage(), safeTrim(question, 160));
            return Optional.empty();
        }
    }

    private QueryMode heuristic(String question) {
        if (containsAny(question,
                "怎么", "如何", "流程", "制度", "规范", "规定", "文档", "知识库", "客服", "报销", "报账", "工单",
                "系统", "平台", "接口", "配置", "手册", "操作", "步骤", "说明", "政策", "规则", "faq")) {
            return QueryMode.KB_QUERY;
        }
        return QueryMode.DIRECT_LLM;
    }

    private static String systemPrompt() {
        return """
                你是企业智能客服的查询决策小模型。
                你的任务：判断用户问题应优先查企业知识库，还是直接由大模型回答。

                返回要求：
                1. 只能输出 JSON
                2. mode 只能是 KB_QUERY 或 DIRECT_LLM
                3. KB_QUERY：问题明显依赖企业内部制度、流程、产品文档、FAQ、操作手册、知识沉淀
                4. DIRECT_LLM：问题更像闲聊、问候、常识问答、开放聊天、写作润色、泛知识提问

                JSON schema:
                {
                  "mode": "KB_QUERY|DIRECT_LLM",
                  "confidence": 0.0-1.0,
                  "reason": "一句话理由"
                }
                """;
    }

    private static String userPrompt(String question, RagAnswerRequest request) {
        return """
                conversationId=%s
                knowledgeBaseId=%s
                用户问题：
                %s
                """.formatted(
                request == null ? "" : String.valueOf(request.conversationId()),
                request == null ? "" : String.valueOf(request.knowledgeBaseId()),
                question
        );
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

    private static QueryMode safeMode(String mode) {
        if (!StringUtils.hasText(mode)) {
            return null;
        }
        try {
            return QueryMode.valueOf(mode.trim().toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            log.debug("[RagIntentDecisionService] QueryMode 解析失败 mode={}", mode, ex);
            return null;
        }
    }

    private static boolean looksLikeGeneralChat(String question) {
        return containsAny(question, "你好", "hello", "hi", "早上好", "晚上好", "谢谢", "你是谁", "讲个笑话", "介绍一下你自己");
    }

    private static boolean containsAny(String text, String... needles) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            if (needle != null && !needle.isBlank() && normalized.contains(needle.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String safeTrim(String text, int maxLen) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }

    public enum QueryMode {
        KB_QUERY,
        DIRECT_LLM
    }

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

    private record DecisionResult(
            String mode,
            double confidence,
            String reason
    ) {
    }
}
