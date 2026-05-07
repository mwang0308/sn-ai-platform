package org.sn.platform.ai.internal.service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.config.RagIntentProperties;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagAnswerResponse;
import org.sn.platform.ai.internal.dto.RagSource;
import org.sn.platform.common.kb.FrontIndexRuleType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import static org.sn.platform.ai.internal.service.VectorIndexService.META_DIRECTORY_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_CHUNK_RULE_TYPE;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_DOCUMENT_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PARENT_CHUNK_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PARENT_TEXT;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PAGE_NO;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_SOURCE_NAME;
import static org.sn.platform.ai.internal.service.RagIntentDecisionService.QueryMode.DIRECT_LLM;
import static org.sn.platform.ai.internal.service.RagIntentDecisionService.QueryMode.KB_QUERY;

@Service
public class RagAgentService {

    private static final Logger log = LoggerFactory.getLogger(RagAgentService.class);

    /**
     * 向量库（Milvus）。
     * <p>
     * 如果你没有启动 Milvus，或把 `spring.ai.vectorstore.type` 配成 `none`，则这里为空，
     * RAG 会自动降级为占位答案（便于前后端联调，不阻塞主流程）。
     */
    private final Optional<VectorStore> vectorStore;
    private final int vectorSearchTimeoutSeconds;
    private final ChatClient chatClient;
    private final int llmTimeoutSeconds;
    private final RagIntentDecisionService ragIntentDecisionService;

    public RagAgentService(
            Optional<VectorStore> vectorStore,
            ChatClient.Builder chatClientBuilder,
            @Value("${sn.ai.rag.vector-search-timeout-seconds:6}") int vectorSearchTimeoutSeconds,
            @Value("${sn.ai.rag.llm-timeout-seconds:20}") int llmTimeoutSeconds,
            RagIntentDecisionService ragIntentDecisionService
    ) {
        this.vectorStore = vectorStore;
        this.chatClient = chatClientBuilder.build();
        this.vectorSearchTimeoutSeconds = Math.max(1, vectorSearchTimeoutSeconds);
        this.llmTimeoutSeconds = Math.max(1, llmTimeoutSeconds);
        this.ragIntentDecisionService = ragIntentDecisionService;
    }

    public RagAnswerResponse answer(RagAnswerRequest request) {
        String question = request.question().trim();
        RagIntentDecisionService.QueryMode queryMode = ragIntentDecisionService.decide(request);
        boolean shouldSearchKb = queryMode == KB_QUERY;
        log.info("[RagAgent] 开始问答 sessionId={} userId={} knowledgeBaseId={} question={} vectorStoreEnabled={}",
                request.sessionId(), request.userId(), request.knowledgeBaseId(), safeTrim(question, 200), vectorStore.isPresent());
        log.info("[RagAgent] 语义判定完成 sessionId={} queryMode={} shouldSearchKb={}", request.sessionId(), queryMode, shouldSearchKb);

        // 第一步：向量检索（Milvus）。如果未启用向量库，则走占位实现。
        List<Document> retrieved = shouldSearchKb ? similaritySearchWithTimeout(question, request.sessionId()) : List.of();
        log.info("[RagAgent] 检索完成 sessionId={} retrievedCount={} bestScore={}",
                request.sessionId(), retrieved.size(), bestScore(retrieved));

        List<RagSource> sources = buildSources(retrieved);

        // 兜底规则（方案文档 8.4 / 9.2）：召回不足/置信度低时不要强答，优先建议转人工。
        boolean looksLikeComplaint = containsAny(question, "投诉", "不满", "生气", "急", "马上", "立刻", "紧急");
        Double bestScore = bestScore(retrieved);
        boolean kbLowConfidence = shouldSearchKb && !retrieved.isEmpty() && bestScore != null && bestScore < 0.40;

        // 第二步：回答生成。命中知识库时走“知识库上下文 + 大模型生成”；未命中时降级到大模型直答。
        String answer = generateAnswer(question, sources);
        boolean llmDirectFallback = !shouldSearchKb || retrieved.isEmpty();
        boolean needHuman = looksLikeComplaint;
        double confidence = bestScore != null ? clamp01(bestScore) : (llmDirectFallback ? 0.68 : (kbLowConfidence ? 0.45 : 0.55));
        String followUpSuggestion = needHuman
                ? "你可以补充更多背景或直接转人工。"
                : (llmDirectFallback
                ? (shouldSearchKb
                    ? "知识库未命中，当前答案来自大模型直答；如需更稳定结果，请补充并发布相关知识。"
                    : "当前问题语义更适合直接由大模型回答，因此未检索知识库。")
                : "如果你能补充更多业务上下文（时间、部门、单据类型等），回答会更准确。");
        log.info("[RagAgent] 问答完成 sessionId={} needHuman={} confidence={} sourcesCount={} answer={}",
                request.sessionId(), needHuman, confidence, sources.size(), safeTrim(answer, 240));
        return new RagAnswerResponse(
                answer,
                sources,
                confidence,
                needHuman,
                followUpSuggestion
        );
    }

    private List<RagSource> buildSources(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        Map<String, RagSourceAccumulator> unique = new LinkedHashMap<>();
        for (Document doc : docs) {
            String key = buildSourceKey(doc);
            unique.computeIfAbsent(key, ignored -> new RagSourceAccumulator(doc)).add(doc);
        }
        return unique.values().stream()
                .map(RagSourceAccumulator::toSource)
                .toList();
    }

    private RagSource toSource(Document doc) {
        String sourceName = asString(doc.getMetadata().get(META_SOURCE_NAME));
        String directoryId = asString(doc.getMetadata().get(META_DIRECTORY_ID));
        String documentId = asString(doc.getMetadata().get(META_DOCUMENT_ID));
        Integer pageNo = asInt(doc.getMetadata().get(META_PAGE_NO));
        String chunkText = resolveSourceChunkText(doc);
        return new RagSource(sourceName, chunkText, directoryId, documentId, pageNo);
    }

    private String buildSourceKey(Document doc) {
        String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
        if (isParentChildRule(chunkRuleType)) {
            String parentChunkId = asString(doc.getMetadata().get(META_PARENT_CHUNK_ID));
            String documentId = asString(doc.getMetadata().get(META_DOCUMENT_ID));
            return firstNonBlank(parentChunkId, firstNonBlank(documentId, safeTrim(doc.getText(), 64)));
        }
        RagSource source = toSource(doc);
        return source.documentId() + "::" + safeTrim(source.chunkText(), 64);
    }

    private String resolveSourceChunkText(Document doc) {
        String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
        if (isParentChildRule(chunkRuleType)) {
            return doc.getText();
        }
        String parentText = asString(doc.getMetadata().get(META_PARENT_TEXT));
        return StringUtils.hasText(parentText) ? parentText : doc.getText();
    }

    private boolean isParentChildRule(String chunkRuleType) {
        return FrontIndexRuleType.PARENT_CHILD.name().equalsIgnoreCase(chunkRuleType);
    }

    private static Double bestScore(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return null;
        }
        Double best = null;
        for (Document d : docs) {
            if (d == null) continue;
            Double score = d.getScore();
            if (score == null) continue;
            if (best == null || score > best) best = score;
        }
        return best;
    }

    private static String safeTrim(String s, int maxLen) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= maxLen) return t;
        return t.substring(0, maxLen) + "...";
    }

    private static String asString(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static String firstNonBlank(String first, String fallback) {
        return StringUtils.hasText(first) ? first : fallback;
    }

    private static Integer asInt(Object o) {
        if (o == null) return null;
        if (o instanceof Integer i) return i;
        if (o instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static double clamp01(double v) {
        if (v < 0.0) return 0.0;
        if (v > 1.0) return 1.0;
        return v;
    }

    private static boolean containsAny(String text, String... needles) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String needle : needles) {
            if (needle == null || needle.isBlank()) {
                continue;
            }
            if (text.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private final class RagSourceAccumulator {

        private final String sourceName;
        private final String directoryId;
        private final String documentId;
        private final Integer pageNo;
        private final LinkedHashSet<String> textParts = new LinkedHashSet<>();

        private RagSourceAccumulator(Document doc) {
            RagSource source = RagAgentService.this.toSource(doc);
            this.sourceName = source.sourceName();
            this.directoryId = source.directoryId();
            this.documentId = source.documentId();
            this.pageNo = source.pageNo();
        }

        private RagSourceAccumulator add(Document doc) {
            String text = resolveSourceChunkText(doc);
            if (StringUtils.hasText(text)) {
                textParts.add(text.trim());
            }
            return this;
        }

        private RagSource toSource() {
            String chunkText = textParts.isEmpty() ? "" : String.join("\n\n", textParts);
            return new RagSource(sourceName, chunkText, directoryId, documentId, pageNo);
        }
    }

    private String generateAnswer(String question, List<RagSource> sources) {
        String systemPrompt;
        String userPrompt;
        if (sources == null || sources.isEmpty()) {
            systemPrompt = """
                    你是企业智能客服助手。
                    当前知识库没有检索到可用片段，请直接基于你的通用知识回答用户问题。
                    要求：
                    1. 用中文简洁回答。
                    2. 不要假装引用了知识库。
                    3. 如果问题依赖企业内部制度、流程或实时信息，而你无法确认，就明确说明并提示用户补充资料或转人工。
                    """;
            userPrompt = "用户问题：\n" + question;
        } else {
            String kbContext = sources.stream()
                    .limit(4)
                    .map(s -> {
                        String sourceName = s.sourceName() == null || s.sourceName().isBlank() ? "未命名知识片段" : s.sourceName();
                        return "来源：" + sourceName + "\n内容：" + safeTrim(s.chunkText(), 500);
                    })
                    .collect(Collectors.joining("\n\n"));
            systemPrompt = """
                    你是企业智能客服助手。
                    请优先基于提供的知识库片段回答，不要脱离上下文臆造企业内部规则。
                    要求：
                    1. 用中文简洁回答。
                    2. 如果知识片段足够，直接给出明确答案。
                    3. 如果知识片段不足以支持确定结论，要明确说明依据不足，再给出谨慎建议。
                    4. 不要编造不存在的制度、金额、联系人或系统地址。
                    """;
            userPrompt = "用户问题：\n" + question + "\n\n知识库片段：\n" + kbContext;
        }
        try {
            String answer = callModelWithTimeout(systemPrompt, userPrompt);
            if (answer != null && !answer.isBlank()) {
                return answer.trim();
            }
        } catch (Exception ex) {
            log.warn("[RagAgent] 大模型生成失败，回退模板回答 error={} question={}", ex.getMessage(), safeTrim(question, 160));
        }
        return buildTemplateFallback(question, sources);
    }

    private String callModelWithTimeout(String systemPrompt, String userPrompt)
            throws InterruptedException, ExecutionException, TimeoutException {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = executor.submit(() -> chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content());
            return future.get(llmTimeoutSeconds, TimeUnit.SECONDS);
        }
    }

    private String buildTemplateFallback(String question, List<RagSource> sources) {
        String contextPreview = sources == null || sources.isEmpty()
                ? "（未检索到有效片段，已回退到模板答复）"
                : sources.stream()
                .limit(3)
                .map(s -> "- " + safeTrim(s.chunkText(), 180))
                .collect(Collectors.joining("\n"));
        return "问题：" + question + "\n\n参考信息：\n" + contextPreview
                + "\n\n当前大模型回答失败。若这是企业内部流程问题，请补充更多上下文或转人工处理。";
    }

    private List<Document> similaritySearchWithTimeout(String question, String sessionId) {
        if (vectorStore.isEmpty()) {
            return List.of();
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = executor.submit(() -> vectorStore.get().similaritySearch(
                    SearchRequest.builder().query(question).topK(4).build()
            ));
            return future.get(vectorSearchTimeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            log.warn("[RagAgent] 向量检索超时，已降级为空结果 sessionId={} timeoutSeconds={} question={}",
                    sessionId, vectorSearchTimeoutSeconds, safeTrim(question, 160));
            return List.of();
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            log.warn("[RagAgent] 向量检索失败，已降级为空结果 sessionId={} error={} question={}",
                    sessionId, cause.getMessage(), safeTrim(question, 160));
            return List.of();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("[RagAgent] 向量检索被中断，已降级为空结果 sessionId={} question={}",
                    sessionId, safeTrim(question, 160));
            return List.of();
        } catch (Exception ex) {
            log.warn("[RagAgent] 向量检索异常，已降级为空结果 sessionId={} error={} question={}",
                    sessionId, ex.getMessage(), safeTrim(question, 160));
            return List.of();
        }
    }
}
