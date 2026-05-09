package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagAnswerResponse;
import org.sn.platform.ai.internal.dto.RagSource;
import org.sn.platform.ai.internal.dto.RagStreamEvent;
import org.sn.platform.common.kb.FrontIndexRuleType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import static org.sn.platform.ai.internal.service.KnowledgeRuleProfileClient.KnowledgeSearchProfile;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_CHUNK_RULE_TYPE;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_DIRECTORY_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_DOCUMENT_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_KB_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PAGE_NO;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PARENT_CHUNK_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PARENT_TEXT;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_SOURCE_NAME;

@Service
public class RagAgentService {

    private static final Logger log = LoggerFactory.getLogger(RagAgentService.class);
    private static final List<String> QUERY_PREFIX_PATTERNS = List.of(
            "请问",
            "麻烦问一下",
            "帮我看下",
            "帮我查下",
            "想问一下",
            "我想问一下",
            "咨询一下",
            "我想咨询一下"
    );
    private static final List<String> QUERY_SUFFIX_PATTERNS = List.of(
            "是什么",
            "是啥",
            "是什么意思",
            "有哪些",
            "有哪几种",
            "怎么操作",
            "怎么处理",
            "怎么走",
            "怎么弄",
            "怎么办",
            "如何操作",
            "如何处理",
            "如何办理",
            "需要什么",
            "要什么材料",
            "吗",
            "呢"
    );
    private static final LinkedHashSet<String> QUERY_STOP_TERMS = new LinkedHashSet<>(List.of(
            "请问", "帮忙", "帮我", "看下", "查下", "咨询", "一下", "一下子", "什么", "哪个", "哪些",
            "怎么", "如何", "是否", "有无", "有没有", "吗", "呢", "呀", "啊", "吧"
    ));

    private final Optional<VectorStore> vectorStore;
    private final int vectorSearchTimeoutSeconds;
    private final ChatClient chatClient;
    private final int llmTimeoutSeconds;
    private final int streamIdleTimeoutSeconds;
    private final int promptSourceLimit;
    private final int promptSourceChunkMaxLength;
    private final boolean secondPassEnabled;
    private final double secondPassLowConfidenceThreshold;
    private final int secondPassMaxQueries;
    private final boolean llmQueryRewriteEnabled;
    private final int secondPassRrfK;
    private final KnowledgeRuleProfileClient knowledgeRuleProfileClient;
    private final KnowledgeChunkClient knowledgeChunkClient;
    private final ObjectMapper objectMapper;

    public RagAgentService(
            Optional<VectorStore> vectorStore,
            ChatClient.Builder chatClientBuilder,
            @Value("${sn.ai.rag.vector-search-timeout-seconds:6}") int vectorSearchTimeoutSeconds,
            @Value("${sn.ai.rag.llm-timeout-seconds:20}") int llmTimeoutSeconds,
            @Value("${sn.ai.rag.stream-idle-timeout-seconds:90}") int streamIdleTimeoutSeconds,
            @Value("${sn.ai.rag.prompt-source-limit:0}") int promptSourceLimit,
            @Value("${sn.ai.rag.prompt-source-chunk-max-length:0}") int promptSourceChunkMaxLength,
            @Value("${sn.ai.rag.second-pass-enabled:true}") boolean secondPassEnabled,
            @Value("${sn.ai.rag.second-pass-low-confidence-threshold:0.45}") double secondPassLowConfidenceThreshold,
            @Value("${sn.ai.rag.second-pass-max-queries:4}") int secondPassMaxQueries,
            @Value("${sn.ai.rag.llm-query-rewrite-enabled:true}") boolean llmQueryRewriteEnabled,
            @Value("${sn.ai.rag.second-pass-rrf-k:60}") int secondPassRrfK,
            KnowledgeRuleProfileClient knowledgeRuleProfileClient,
            KnowledgeChunkClient knowledgeChunkClient,
            ObjectMapper objectMapper
    ) {
        this.vectorStore = vectorStore;
        this.chatClient = chatClientBuilder.build();
        this.vectorSearchTimeoutSeconds = Math.max(1, vectorSearchTimeoutSeconds);
        this.llmTimeoutSeconds = Math.max(1, llmTimeoutSeconds);
        this.streamIdleTimeoutSeconds = Math.max(1, streamIdleTimeoutSeconds);
        this.promptSourceLimit = promptSourceLimit;
        this.promptSourceChunkMaxLength = promptSourceChunkMaxLength;
        this.secondPassEnabled = secondPassEnabled;
        this.secondPassLowConfidenceThreshold = clamp01(secondPassLowConfidenceThreshold);
        this.secondPassMaxQueries = Math.max(1, secondPassMaxQueries);
        this.llmQueryRewriteEnabled = llmQueryRewriteEnabled;
        this.secondPassRrfK = Math.max(1, secondPassRrfK);
        this.knowledgeRuleProfileClient = knowledgeRuleProfileClient;
        this.knowledgeChunkClient = knowledgeChunkClient;
        this.objectMapper = objectMapper;
    }

    public RagAnswerResponse answer(RagAnswerRequest request) {
        AnswerContext context = prepareAnswerContext(request);
        String answer = generateAnswer(context.question(), context.sources());
        log.info("[RagAgent] 问答完成 sessionId={} needHuman={} confidence={} sourcesCount={} answer={}",
                request.sessionId(),
                context.needHuman(),
                context.confidence(),
                context.sources().size(),
                safeTrim(answer, 240));
        return new RagAnswerResponse(
                answer,
                context.sources(),
                context.confidence(),
                context.needHuman(),
                buildFollowUpSuggestion(context.shouldSearchKb(), context.sources().isEmpty(), context.kbLowConfidence(), context.needHuman())
        );
    }

    public void streamAnswer(RagAnswerRequest request, Consumer<RagStreamEvent> eventConsumer, Runnable completionCallback) {
        AnswerContext context = prepareAnswerContext(request);
        emit(eventConsumer, new RagStreamEvent(
                "status",
                request.sessionId(),
                request.knowledgeBaseId(),
                context.shouldSearchKb() ? context.searchingMessage() : "未提供知识库，直接生成回答...",
                null,
                null,
                null,
                null,
                null
        ));
        emit(eventConsumer, new RagStreamEvent(
                "retrieved",
                request.sessionId(),
                request.knowledgeBaseId(),
                context.retrievalMessage(),
                null,
                null,
                context.confidence(),
                context.needHuman(),
                context.sources()
        ));
        emit(eventConsumer, new RagStreamEvent(
                "status",
                request.sessionId(),
                request.knowledgeBaseId(),
                "开始调用大模型生成回答...",
                null,
                null,
                null,
                null,
                null
        ));
        String answer = streamAnswerContent(request, context, eventConsumer);
        emit(eventConsumer, new RagStreamEvent(
                "complete",
                request.sessionId(),
                request.knowledgeBaseId(),
                "回答生成完成。",
                null,
                answer,
                context.confidence(),
                context.needHuman(),
                context.sources()
        ));
        completionCallback.run();
    }

    private String streamAnswerContent(
            RagAnswerRequest request,
            AnswerContext context,
            Consumer<RagStreamEvent> eventConsumer
    ) {
        PromptBundle prompts = buildPromptBundle(context.question(), context.sources());
        StringBuilder answer = new StringBuilder();
        AtomicBoolean firstChunkReceived = new AtomicBoolean(false);
        try {
            Flux<String> contentFlux = chatClient.prompt()
                    .system(prompts.systemPrompt())
                    .user(prompts.userPrompt())
                    .stream()
                    .content()
                    .timeout(Duration.ofSeconds(streamIdleTimeoutSeconds));
            contentFlux.doOnNext(chunk -> {
                        if (!StringUtils.hasText(chunk)) {
                            return;
                        }
                        if (firstChunkReceived.compareAndSet(false, true)) {
                            emit(eventConsumer, new RagStreamEvent(
                                    "status",
                                    request.sessionId(),
                                    request.knowledgeBaseId(),
                                    "模型开始流式输出回答...",
                                    null,
                                    null,
                                    null,
                                    null,
                                    null
                            ));
                        }
                        answer.append(chunk);
                        emit(eventConsumer, new RagStreamEvent(
                                "delta",
                                request.sessionId(),
                                request.knowledgeBaseId(),
                                null,
                                chunk,
                                null,
                                null,
                                null,
                                null
                        ));
                    })
                    .blockLast();
            if (StringUtils.hasText(answer.toString())) {
                return answer.toString().trim();
            }
        } catch (Exception ex) {
            log.warn("[RagAgent] 流式生成失败，回退普通生成 error={} idleTimeoutSeconds={} question={}",
                    ex.getMessage(), streamIdleTimeoutSeconds, safeTrim(context.question(), 160));
            emit(eventConsumer, new RagStreamEvent(
                    "status",
                    request.sessionId(),
                    request.knowledgeBaseId(),
                    "模型流式输出失败，回退模板回答...",
                    null,
                    null,
                    null,
                    null,
                    null
            ));
        }
        String fallbackAnswer = buildTemplateFallback(context.question(), context.sources());
        for (String chunk : splitAnswerForSse(fallbackAnswer)) {
            emit(eventConsumer, new RagStreamEvent(
                    "delta",
                    request.sessionId(),
                    request.knowledgeBaseId(),
                    null,
                    chunk,
                    null,
                    null,
                    null,
                    null
            ));
        }
        return fallbackAnswer;
    }

    private AnswerContext prepareAnswerContext(RagAnswerRequest request) {
        String question = request.question().trim();
        boolean shouldSearchKb = StringUtils.hasText(request.knowledgeBaseId());
        KnowledgeSearchProfile profile = shouldSearchKb
                ? knowledgeRuleProfileClient.resolveProfile(request.knowledgeBaseId())
                : KnowledgeSearchProfile.defaultProfile(request.knowledgeBaseId());

        log.info("[RagAgent] 开始问答 sessionId={} userId={} knowledgeBaseId={} question={} vectorStoreEnabled={} frontIndexType={} topK={} candidateK={}",
                request.sessionId(),
                request.userId(),
                request.knowledgeBaseId(),
                safeTrim(question, 200),
                vectorStore.isPresent(),
                profile.frontIndexType(),
                profile.topK(),
                profile.candidateK());
        log.info("[RagAgent] 检索策略确定 sessionId={} shouldSearchKb={} mixedRuleTypes={} fileRetrievalMode={} chunkConfig={}",
                request.sessionId(), shouldSearchKb, profile.mixedRuleTypes(), profile.fileRetrievalMode(), profile.chunkConfig());

        List<Document> retrieved = shouldSearchKb ? similaritySearchWithTimeout(question, request.sessionId(), profile) : List.of();
        boolean secondPassUsed = false;
        Double bestScore = bestScore(retrieved);
        if (shouldTriggerSecondPass(shouldSearchKb, retrieved, bestScore)) {
            List<Document> secondPassDocs = secondPassRetrieve(question, request.sessionId(), profile);
            if (!secondPassDocs.isEmpty()) {
                retrieved = secondPassDocs;
                bestScore = bestScore(retrieved);
                secondPassUsed = true;
            }
        }
        Map<String, String> parentChunkTextMap = loadParentChunkTextMap(retrieved);
        List<RagSource> sources = buildSources(retrieved, parentChunkTextMap);
        boolean looksLikeComplaint = containsAny(question, "投诉", "不满", "生气", "急", "马上", "立刻", "紧急");
        boolean kbLowConfidence = shouldSearchKb && !retrieved.isEmpty() && bestScore != null && bestScore < 0.40;
        boolean needHuman = looksLikeComplaint;
        double confidence = bestScore != null ? clamp01(bestScore) : (shouldSearchKb ? (kbLowConfidence ? 0.45 : 0.55) : 0.68);

        log.info("[RagAgent] 检索完成 sessionId={} retrievedCount={} bestScore={} frontIndexType={}",
                request.sessionId(), retrieved.size(), bestScore, profile.frontIndexType());

        String searchingMessage;
        if (!shouldSearchKb) {
            searchingMessage = "未提供知识库，跳过向量检索。";
        } else if (profile.mixedRuleTypes()) {
            searchingMessage = "开始按混合前索引规则检索知识库...";
        } else if (StringUtils.hasText(profile.frontIndexType())) {
            searchingMessage = "开始按前索引规则 " + profile.frontIndexType() + " 检索知识库...";
        } else {
            searchingMessage = "开始检索知识库...";
        }

        String retrievalMessage;
        if (!shouldSearchKb) {
            retrievalMessage = "未提供知识库，直接生成回答。";
        } else if (sources.isEmpty()) {
            retrievalMessage = secondPassUsed
                    ? "知识库首轮与二次召回均未命中有效片段，开始基于通用能力补全回答。"
                    : "知识库未命中有效片段，开始基于通用能力补全回答。";
        } else if (profile.mixedRuleTypes()) {
            retrievalMessage = secondPassUsed
                    ? "已按混合前索引规则完成二次召回并命中知识片段，开始润色回答。"
                    : "已按混合前索引规则命中知识片段，开始润色回答。";
        } else if (StringUtils.hasText(profile.frontIndexType())) {
            retrievalMessage = secondPassUsed
                    ? "已按前索引规则 " + profile.frontIndexType() + " 完成二次召回并命中知识片段，开始润色回答。"
                    : "已按前索引规则 " + profile.frontIndexType() + " 命中知识片段，开始润色回答。";
        } else {
            retrievalMessage = secondPassUsed
                    ? "已完成二次召回并命中知识片段，开始润色回答。"
                    : "已命中知识片段，开始润色回答。";
        }

        return new AnswerContext(
                question,
                shouldSearchKb,
                sources,
                confidence,
                needHuman,
                kbLowConfidence,
                searchingMessage,
                retrievalMessage
        );
    }

    private List<Document> similaritySearchWithTimeout(String question, String sessionId, KnowledgeSearchProfile profile) {
        return similaritySearchWithTimeout(question, sessionId, profile, profile.topK(), profile.candidateK());
    }

    private List<Document> similaritySearchWithTimeout(
            String question,
            String sessionId,
            KnowledgeSearchProfile profile,
            int topKLimit,
            int candidateKLimit
    ) {
        if (vectorStore.isEmpty()) {
            return List.of();
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = executor.submit(() -> {
                List<Document> candidates = vectorStore.get().similaritySearch(
                        SearchRequest.builder()
                                .query(question)
                                .topK(Math.max(candidateKLimit, topKLimit))
                                .build()
                );
                return filterRetrievedDocuments(candidates, profile, topKLimit);
            });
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

    private List<Document> filterRetrievedDocuments(List<Document> candidates, KnowledgeSearchProfile profile, int topKLimit) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<Document> filtered = new ArrayList<>();
        for (Document doc : candidates) {
            if (!matchesKnowledgeBase(doc, profile.knowledgeBaseId())) {
                continue;
            }
            if (!matchesFrontIndexRule(doc, profile)) {
                continue;
            }
            filtered.add(doc);
            if (filtered.size() >= topKLimit) {
                break;
            }
        }
        return filtered;
    }

    private boolean shouldTriggerSecondPass(boolean shouldSearchKb, List<Document> retrieved, Double bestScore) {
        if (!secondPassEnabled || !shouldSearchKb) {
            return false;
        }
        if (retrieved == null || retrieved.isEmpty()) {
            return true;
        }
        return bestScore != null && bestScore < secondPassLowConfidenceThreshold;
    }

    private List<Document> secondPassRetrieve(String question, String sessionId, KnowledgeSearchProfile profile) {
        List<String> expandedQueries = buildExpandedQueries(question);
        if (expandedQueries.isEmpty()) {
            return List.of();
        }
        int boostedTopK = Math.clamp(Math.max(profile.topK() * 2, 6), profile.topK(), 12);
        int boostedCandidateK = Math.max(profile.candidateK(), Math.max(boostedTopK * 4, 24));
        Map<String, RankedDocument> fused = new LinkedHashMap<>();
        for (int queryIndex = 0; queryIndex < expandedQueries.size(); queryIndex++) {
            String query = expandedQueries.get(queryIndex);
            List<Document> rawDocs = similaritySearchWithTimeout(query, sessionId, profile, boostedTopK, boostedCandidateK);
            List<Document> docs = deduplicateRetrievedDocuments(rawDocs, profile);
            log.info("[RagAgent] 二次召回检索 sessionId={} queryIndex={} query={} rawHits={} dedupHits={}",
                    sessionId, queryIndex + 1, safeTrim(query, 120), rawDocs.size(), docs.size());
            for (int rank = 0; rank < docs.size(); rank++) {
                final int currentRank = rank;
                Document doc = docs.get(rank);
                String key = buildRetrievalKey(doc);
                fused.compute(key, (ignored, existing) -> mergeRankedDocument(existing, doc, currentRank));
            }
        }
        List<Document> docs = fused.values().stream()
                .sorted(Comparator.comparing(RankedDocument::fusedScore).reversed()
                        .thenComparing(item -> item.bestVectorScore() == null ? Double.NEGATIVE_INFINITY : item.bestVectorScore(),
                                Comparator.reverseOrder()))
                .limit(profile.topK())
                .map(RankedDocument::document)
                .toList();
        return deduplicateRetrievedDocuments(docs, profile);
    }

    private List<Document> deduplicateRetrievedDocuments(List<Document> docs, KnowledgeSearchProfile profile) {
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        if (profile != null && FrontIndexRuleType.PARENT_CHILD.name().equalsIgnoreCase(profile.frontIndexType())) {
            return deduplicateParentChildDocuments(docs);
        }
        Map<String, Document> dedup = new LinkedHashMap<>();
        for (Document doc : docs) {
            String key = buildRetrievalKey(doc);
            Document existing = dedup.get(key);
            if (existing == null || compareScore(doc.getScore(), existing.getScore()) > 0) {
                dedup.put(key, doc);
            }
        }
        return dedup.values().stream()
                .sorted(Comparator.comparing(
                        (Document item) -> item.getScore() == null ? Double.NEGATIVE_INFINITY : item.getScore())
                        .reversed())
                .toList();
    }

    private List<Document> deduplicateParentChildDocuments(List<Document> docs) {
        Map<String, Document> dedup = new LinkedHashMap<>();
        for (Document doc : docs) {
            String parentChunkId = asString(doc.getMetadata().get(META_PARENT_CHUNK_ID));
            String key = StringUtils.hasText(parentChunkId)
                    ? parentChunkId
                    : buildRetrievalKey(doc);
            Document existing = dedup.get(key);
            if (existing == null || compareScore(doc.getScore(), existing.getScore()) > 0) {
                dedup.put(key, doc);
            }
        }
        return dedup.values().stream()
                .sorted(Comparator.comparing(
                        (Document item) -> item.getScore() == null ? Double.NEGATIVE_INFINITY : item.getScore())
                        .reversed())
                .toList();
    }

    private RankedDocument mergeRankedDocument(RankedDocument existing, Document doc, int rank) {
        double rrfScore = 1.0d / (secondPassRrfK + rank + 1);
        if (existing == null) {
            return new RankedDocument(doc, rrfScore, doc.getScore(), 1);
        }
        Document preferred = compareScore(doc.getScore(), existing.bestVectorScore()) > 0 ? doc : existing.document();
        return new RankedDocument(
                preferred,
                existing.fusedScore() + rrfScore,
                maxScore(existing.bestVectorScore(), doc.getScore()),
                existing.hitQueryCount() + 1
        );
    }

    private Double maxScore(Double left, Double right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return Math.max(left, right);
    }

    private List<String> buildExpandedQueries(String question) {
        List<String> llmQueries = rewriteQueriesByLlm(question);
        if (!llmQueries.isEmpty()) {
            return llmQueries;
        }
        return buildExpandedQueriesByRule(question);
    }

    private List<String> buildExpandedQueriesByRule(String question) {
        if (!StringUtils.hasText(question)) {
            return List.of();
        }
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        String normalized = normalizeQuestion(question);
        queries.add(normalized);

        String subject = extractQuerySubject(normalized);
        if (StringUtils.hasText(subject) && !subject.equals(normalized)) {
            queries.add(subject);
        }

        String keywordQuery = extractKeywordQuery(subject);
        if (StringUtils.hasText(keywordQuery) && !keywordQuery.equals(subject)) {
            queries.add(keywordQuery);
        }

        for (String template : buildIntentTemplates(normalized, firstNonBlank(keywordQuery, subject))) {
            if (StringUtils.hasText(template)) {
                queries.add(template);
            }
        }

        return queries.stream()
                .filter(StringUtils::hasText)
                .map(RagAgentService::normalizeSpaces)
                .filter(StringUtils::hasText)
                .limit(secondPassMaxQueries)
                .toList();
    }

    private List<String> rewriteQueriesByLlm(String question) {
        if (!llmQueryRewriteEnabled || !StringUtils.hasText(question)) {
            return List.of();
        }
        String systemPrompt = """
                你是企业知识库检索改写器。
                任务：把用户问题改写成更适合知识库检索的查询短语。

                要求：
                1. 输出 JSON
                2. 字段名固定为 queries
                3. queries 是字符串数组，返回 2 到 4 条
                4. 每条 query 保留原问题的业务主体、术语、流程对象、单据对象
                5. 不要编造答案，不要解释，不要输出 markdown
                6. query 应偏向检索表达，例如“差旅报销 发票要求”“采购申请 流程”

                JSON 格式：
                {"queries":["q1","q2","q3"]}
                """;
        String userPrompt = "用户问题：\n" + question;
        try {
            String raw = callModelWithTimeout(systemPrompt, userPrompt);
            List<String> parsed = parseRewriteQueries(raw);
            if (!parsed.isEmpty()) {
                return parsed;
            }
        } catch (Exception ex) {
            log.warn("[RagAgent] LLM query rewrite 失败，回退规则改写 error={} question={}",
                    ex.getMessage(), safeTrim(question, 160));
        }
        return List.of();
    }

    private List<String> parseRewriteQueries(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        LinkedHashSet<String> queries = new LinkedHashSet<>();
        try {
            JsonNode root = objectMapper.readTree(extractJsonObject(raw));
            JsonNode queryNode = root.get("queries");
            if (queryNode != null && queryNode.isArray()) {
                for (JsonNode item : queryNode) {
                    if (item != null && item.isTextual()) {
                        String value = normalizeSpaces(item.asText());
                        if (StringUtils.hasText(value)) {
                            queries.add(value);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // fall back to empty
        }
        return queries.stream().limit(secondPassMaxQueries).toList();
    }

    private String extractKeywordQuery(String question) {
        if (!StringUtils.hasText(question)) {
            return "";
        }
        String cleaned = question
                .replaceAll("[,，。.!！？?、:/\\\\()（）\\[\\]{}\"'“”‘’]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (!StringUtils.hasText(cleaned)) {
            return "";
        }
        String[] rawTokens = cleaned.split("\\s+");
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (String token : rawTokens) {
            String value = normalizeSpaces(token);
            if (!StringUtils.hasText(value) || value.length() <= 1) {
                continue;
            }
            if (QUERY_STOP_TERMS.contains(value)) {
                continue;
            }
            tokens.add(value);
            if (tokens.size() >= 6) {
                break;
            }
        }
        return String.join(" ", tokens);
    }

    private String extractQuerySubject(String normalizedQuestion) {
        if (!StringUtils.hasText(normalizedQuestion)) {
            return "";
        }
        String subject = normalizedQuestion;
        for (String prefix : QUERY_PREFIX_PATTERNS) {
            if (subject.startsWith(prefix)) {
                subject = subject.substring(prefix.length()).trim();
            }
        }
        for (String suffix : QUERY_SUFFIX_PATTERNS) {
            if (subject.endsWith(suffix)) {
                subject = subject.substring(0, subject.length() - suffix.length()).trim();
            }
        }
        subject = subject.replaceAll("^(关于|针对)", "").trim();
        subject = subject.replaceAll("(相关|方面)$", "").trim();
        return normalizeSpaces(subject);
    }

    private List<String> buildIntentTemplates(String normalizedQuestion, String subject) {
        if (!StringUtils.hasText(subject)) {
            return List.of();
        }
        List<String> templates = new ArrayList<>();
        if (containsAny(normalizedQuestion, "怎么", "如何", "步骤", "流程", "办理", "操作")) {
            templates.add(subject + " 流程");
            templates.add(subject + " 操作步骤");
            templates.add(subject + " 办理说明");
        }
        if (containsAny(normalizedQuestion, "是什么", "含义", "定义", "说明")) {
            templates.add(subject + " 定义");
            templates.add(subject + " 说明");
            templates.add(subject + " 规则说明");
        }
        if (containsAny(normalizedQuestion, "需要", "材料", "条件", "要求", "准备")) {
            templates.add(subject + " 要求");
            templates.add(subject + " 所需材料");
            templates.add(subject + " 条件");
        }
        if (containsAny(normalizedQuestion, "谁", "哪里", "联系", "负责人")) {
            templates.add(subject + " 联系方式");
            templates.add(subject + " 负责人");
        }
        if (containsAny(normalizedQuestion, "多久", "时间", "时效")) {
            templates.add(subject + " 时效");
            templates.add(subject + " 时间要求");
        }
        if (templates.isEmpty()) {
            templates.add(subject + " 规则");
            templates.add(subject + " 说明");
        }
        return templates;
    }

    private String normalizeQuestion(String question) {
        return normalizeSpaces(question)
                .replace('？', ' ')
                .replace('?', ' ')
                .trim();
    }

    private String buildRetrievalKey(Document doc) {
        String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
        if (isParentChildRule(chunkRuleType)) {
            String parentChunkId = asString(doc.getMetadata().get(META_PARENT_CHUNK_ID));
            if (StringUtils.hasText(parentChunkId)) {
                return "parent::" + parentChunkId;
            }
        }
        String sourceChunkId = asString(doc.getMetadata().get(VectorIndexService.META_SOURCE_CHUNK_ID));
        if (StringUtils.hasText(sourceChunkId)) {
            return "source::" + sourceChunkId;
        }
        String chunkId = asString(doc.getMetadata().get(VectorIndexService.META_CHUNK_ID));
        if (StringUtils.hasText(chunkId)) {
            return "chunk::" + chunkId;
        }
        String documentId = asString(doc.getMetadata().get(META_DOCUMENT_ID));
        String sourceName = asString(doc.getMetadata().get(META_SOURCE_NAME));
        String textKey = safeTrim(resolveSourceChunkText(doc, Map.of()), 64);
        return firstNonBlank(documentId, firstNonBlank(sourceName, "")) + "::" + textKey;
    }

    private static int compareScore(Double current, Double existing) {
        double left = current == null ? Double.NEGATIVE_INFINITY : current;
        double right = existing == null ? Double.NEGATIVE_INFINITY : existing;
        return Double.compare(left, right);
    }

    private boolean matchesKnowledgeBase(Document doc, String knowledgeBaseId) {
        if (!StringUtils.hasText(knowledgeBaseId)) {
            return true;
        }
        String metaKbId = asString(doc.getMetadata().get(META_KB_ID));
        if (StringUtils.hasText(metaKbId)) {
            return knowledgeBaseId.equalsIgnoreCase(metaKbId);
        }
        String directoryId = asString(doc.getMetadata().get(META_DIRECTORY_ID));
        return knowledgeBaseId.equalsIgnoreCase(directoryId);
    }

    private boolean matchesFrontIndexRule(Document doc, KnowledgeSearchProfile profile) {
        if (profile.mixedRuleTypes() || !StringUtils.hasText(profile.frontIndexType())) {
            return true;
        }
        String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
        return profile.frontIndexType().equalsIgnoreCase(chunkRuleType);
    }

    private Map<String, String> loadParentChunkTextMap(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return Map.of();
        }
        LinkedHashSet<String> parentChunkIds = new LinkedHashSet<>();
        for (Document doc : docs) {
            if (doc == null) {
                continue;
            }
            String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
            if (!isParentChildRule(chunkRuleType)) {
                continue;
            }
            String parentChunkId = asString(doc.getMetadata().get(META_PARENT_CHUNK_ID));
            if (StringUtils.hasText(parentChunkId)) {
                parentChunkIds.add(parentChunkId);
            }
        }
        if (parentChunkIds.isEmpty()) {
            return Map.of();
        }
        return knowledgeChunkClient.loadChunkTextsByIds(parentChunkIds);
    }

    private List<RagSource> buildSources(List<Document> docs, Map<String, String> parentChunkTextMap) {
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        Map<String, RagSourceAccumulator> unique = new LinkedHashMap<>();
        for (Document doc : docs) {
            String key = buildSourceKey(doc);
            unique.computeIfAbsent(key, ignored -> new RagSourceAccumulator(doc, parentChunkTextMap))
                    .add(doc, parentChunkTextMap);
        }
        return unique.values().stream()
                .map(RagSourceAccumulator::toSource)
                .toList();
    }

    private RagSource toSource(Document doc, Map<String, String> parentChunkTextMap) {
        String sourceName = asString(doc.getMetadata().get(META_SOURCE_NAME));
        String directoryId = asString(doc.getMetadata().get(META_DIRECTORY_ID));
        String documentId = asString(doc.getMetadata().get(META_DOCUMENT_ID));
        Integer pageNo = asInt(doc.getMetadata().get(META_PAGE_NO));
        String chunkText = resolveSourceChunkText(doc, parentChunkTextMap);
        return new RagSource(sourceName, chunkText, directoryId, documentId, pageNo);
    }

    private String buildSourceKey(Document doc) {
        String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
        if (isParentChildRule(chunkRuleType)) {
            String parentChunkId = asString(doc.getMetadata().get(META_PARENT_CHUNK_ID));
            String documentId = asString(doc.getMetadata().get(META_DOCUMENT_ID));
            return firstNonBlank(parentChunkId, firstNonBlank(documentId, safeTrim(doc.getText(), 64)));
        }
        RagSource source = toSource(doc, Map.of());
        return source.documentId() + "::" + safeTrim(source.chunkText(), 64);
    }

    private String resolveSourceChunkText(Document doc, Map<String, String> parentChunkTextMap) {
        String chunkRuleType = asString(doc.getMetadata().get(META_CHUNK_RULE_TYPE));
        if (isParentChildRule(chunkRuleType)) {
            String parentChunkId = asString(doc.getMetadata().get(META_PARENT_CHUNK_ID));
            String parentText = parentChunkTextMap == null ? null : parentChunkTextMap.get(parentChunkId);
            return StringUtils.hasText(parentText) ? parentText : doc.getText();
        }
        String parentText = asString(doc.getMetadata().get(META_PARENT_TEXT));
        return StringUtils.hasText(parentText) ? parentText : doc.getText();
    }

    private boolean isParentChildRule(String chunkRuleType) {
        return FrontIndexRuleType.PARENT_CHILD.name().equalsIgnoreCase(chunkRuleType);
    }

    private String generateAnswer(String question, List<RagSource> sources) {
        PromptBundle prompts = buildPromptBundle(question, sources);
        try {
            String answer = callModelWithTimeout(prompts.systemPrompt(), prompts.userPrompt());
            if (StringUtils.hasText(answer)) {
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

    private PromptBundle buildPromptBundle(String question, List<RagSource> sources) {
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
                    4. 优先使用自然语言段落或编号列表回答，不要输出 Markdown 表格，不要输出 HTML 标签。
                    """;
            userPrompt = "用户问题：\n" + question;
        } else {
            String kbContext = limitSourcesForPrompt(sources).stream()
                    .map(source -> {
                        String sourceName = StringUtils.hasText(source.sourceName()) ? source.sourceName() : "未命名知识片段";
                        return "来源：" + sourceName + "\n内容：" + trimForPrompt(source.chunkText());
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
                    5. 优先使用自然语言段落或编号列表回答，不要输出 Markdown 表格，不要输出 HTML 标签。
                    """;
            userPrompt = "用户问题：\n" + question + "\n\n知识库片段：\n" + kbContext;
        }
        return new PromptBundle(systemPrompt, userPrompt);
    }

    private List<RagSource> limitSourcesForPrompt(List<RagSource> sources) {
        if (sources == null || sources.isEmpty()) {
            return List.of();
        }
        if (promptSourceLimit <= 0 || sources.size() <= promptSourceLimit) {
            return sources;
        }
        return sources.stream().limit(promptSourceLimit).toList();
    }

    private String trimForPrompt(String text) {
        if (promptSourceChunkMaxLength <= 0) {
            return text == null ? "" : text.trim();
        }
        return safeTrim(text, promptSourceChunkMaxLength);
    }

    private String buildTemplateFallback(String question, List<RagSource> sources) {
        String contextPreview = sources == null || sources.isEmpty()
                ? "（未检索到有效片段，已回退到模板答复）"
                : sources.stream()
                .limit(3)
                .map(source -> "- " + safeTrim(source.chunkText(), 180))
                .collect(Collectors.joining("\n"));
        return "问题：" + question + "\n\n参考信息：\n" + contextPreview
                + "\n\n当前大模型回答失败。若这是企业内部流程问题，请补充更多上下文或转人工处理。";
    }

    private String buildFollowUpSuggestion(boolean shouldSearchKb, boolean emptySources, boolean kbLowConfidence, boolean needHuman) {
        if (needHuman) {
            return "你可以补充更多背景或直接转人工。";
        }
        if (!shouldSearchKb) {
            return "当前未提供知识库范围，答案未使用知识库检索结果。";
        }
        if (emptySources) {
            return "知识库未命中，当前答案仅做通用补全；如需稳定结果，请补充并发布相关知识。";
        }
        if (kbLowConfidence) {
            return "已命中知识片段，但相关度一般，建议结合原文溯源复核。";
        }
        return "如果你能补充更多业务上下文（时间、部门、单据类型等），回答会更准确。";
    }

    private List<String> splitAnswerForSse(String answer) {
        if (!StringUtils.hasText(answer)) {
            return List.of("（空响应）");
        }
        List<String> chunks = new ArrayList<>();
        String normalized = answer.replace("\r\n", "\n");
        for (String paragraph : normalized.split("\n")) {
            String text = paragraph.trim();
            if (text.isBlank()) {
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                current.append(ch);
                boolean sentenceEnd = "。！？；!?;".indexOf(ch) >= 0;
                if (sentenceEnd || current.length() >= 48) {
                    chunks.add(current.toString());
                    current.setLength(0);
                }
            }
            if (current.length() > 0) {
                chunks.add(current.toString());
            }
        }
        return chunks.isEmpty() ? List.of(answer) : chunks;
    }

    private static void emit(Consumer<RagStreamEvent> eventConsumer, RagStreamEvent event) {
        if (eventConsumer != null && event != null) {
            eventConsumer.accept(event);
        }
    }

    private static Double bestScore(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return null;
        }
        Double best = null;
        for (Document doc : docs) {
            if (doc == null || doc.getScore() == null) {
                continue;
            }
            if (best == null || doc.getScore() > best) {
                best = doc.getScore();
            }
        }
        return best;
    }

    private static boolean containsAny(String text, String... needles) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String needle : needles) {
            if (StringUtils.hasText(needle) && text.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static double clamp01(double value) {
        if (value < 0.0) {
            return 0.0;
        }
        if (value > 1.0) {
            return 1.0;
        }
        return value;
    }

    private static String safeTrim(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer asInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Integer i) {
            return i;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String firstNonBlank(String first, String fallback) {
        return StringUtils.hasText(first) ? first : fallback;
    }

    private static String normalizeSpaces(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.trim().replaceAll("\\s+", " ");
    }

    private static String extractJsonObject(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "{}";
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return raw.substring(start, end + 1);
        }
        return raw;
    }

    private final class RagSourceAccumulator {

        private final String sourceName;
        private final String directoryId;
        private final String documentId;
        private final Integer pageNo;
        private final LinkedHashSet<String> textParts = new LinkedHashSet<>();

        private RagSourceAccumulator(Document doc, Map<String, String> parentChunkTextMap) {
            RagSource source = RagAgentService.this.toSource(doc, parentChunkTextMap);
            this.sourceName = source.sourceName();
            this.directoryId = source.directoryId();
            this.documentId = source.documentId();
            this.pageNo = source.pageNo();
        }

        private RagSourceAccumulator add(Document doc, Map<String, String> parentChunkTextMap) {
            String text = resolveSourceChunkText(doc, parentChunkTextMap);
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

    private record PromptBundle(String systemPrompt, String userPrompt) {
    }

    private record RankedDocument(
            Document document,
            double fusedScore,
            Double bestVectorScore,
            int hitQueryCount
    ) {
    }

    private record AnswerContext(
            String question,
            boolean shouldSearchKb,
            List<RagSource> sources,
            double confidence,
            boolean needHuman,
            boolean kbLowConfidence,
            String searchingMessage,
            String retrievalMessage
    ) {
    }
}
