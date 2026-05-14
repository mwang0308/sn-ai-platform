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
    private static final String ANSWER_MODE_KB_HIT = "KB_HIT";
    private static final String ANSWER_MODE_KB_MISS_LLM_FALLBACK = "KB_MISS_LLM_FALLBACK";
    private static final String ANSWER_MODE_LLM_ONLY = "LLM_ONLY";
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
    private final int promptEvidenceSentenceLimit;
    private final int promptEvidenceMaxLength;
    private final int promptTotalEvidenceMaxLength;
    private final boolean llmEvidenceOrganizerEnabled;
    private final int llmEvidenceOrganizerMinSourceCount;
    private final int llmEvidenceOrganizerMinTotalLength;
    private final boolean secondPassEnabled;
    private final double secondPassLowConfidenceThreshold;
    private final int secondPassMaxQueries;
    private final boolean llmQueryRewriteEnabled;
    private final int secondPassRrfK;
    private final KnowledgeRuleProfileClient knowledgeRuleProfileClient;
    private final KnowledgeChunkClient knowledgeChunkClient;
    private final ConversationHistoryService conversationHistoryService;
    private final ObjectMapper objectMapper;

    public RagAgentService(
            Optional<VectorStore> vectorStore,
            ChatClient.Builder chatClientBuilder,
            @Value("${sn.ai.rag.vector-search-timeout-seconds:6}") int vectorSearchTimeoutSeconds,
            @Value("${sn.ai.rag.llm-timeout-seconds:20}") int llmTimeoutSeconds,
            @Value("${sn.ai.rag.stream-idle-timeout-seconds:90}") int streamIdleTimeoutSeconds,
            @Value("${sn.ai.rag.prompt-source-limit:0}") int promptSourceLimit,
            @Value("${sn.ai.rag.prompt-source-chunk-max-length:0}") int promptSourceChunkMaxLength,
            @Value("${sn.ai.rag.prompt-evidence-sentence-limit:4}") int promptEvidenceSentenceLimit,
            @Value("${sn.ai.rag.prompt-evidence-max-length:420}") int promptEvidenceMaxLength,
            @Value("${sn.ai.rag.prompt-total-evidence-max-length:2600}") int promptTotalEvidenceMaxLength,
            @Value("${sn.ai.rag.llm-evidence-organizer-enabled:true}") boolean llmEvidenceOrganizerEnabled,
            @Value("${sn.ai.rag.llm-evidence-organizer-min-source-count:3}") int llmEvidenceOrganizerMinSourceCount,
            @Value("${sn.ai.rag.llm-evidence-organizer-min-total-length:1600}") int llmEvidenceOrganizerMinTotalLength,
            @Value("${sn.ai.rag.second-pass-enabled:true}") boolean secondPassEnabled,
            @Value("${sn.ai.rag.second-pass-low-confidence-threshold:0.45}") double secondPassLowConfidenceThreshold,
            @Value("${sn.ai.rag.second-pass-max-queries:4}") int secondPassMaxQueries,
            @Value("${sn.ai.rag.llm-query-rewrite-enabled:true}") boolean llmQueryRewriteEnabled,
            @Value("${sn.ai.rag.second-pass-rrf-k:60}") int secondPassRrfK,
            KnowledgeRuleProfileClient knowledgeRuleProfileClient,
            KnowledgeChunkClient knowledgeChunkClient,
            ConversationHistoryService conversationHistoryService,
            ObjectMapper objectMapper
    ) {
        this.vectorStore = vectorStore;
        this.chatClient = chatClientBuilder.build();
        this.vectorSearchTimeoutSeconds = Math.max(1, vectorSearchTimeoutSeconds);
        this.llmTimeoutSeconds = Math.max(1, llmTimeoutSeconds);
        this.streamIdleTimeoutSeconds = Math.max(1, streamIdleTimeoutSeconds);
        this.promptSourceLimit = promptSourceLimit;
        this.promptSourceChunkMaxLength = promptSourceChunkMaxLength;
        this.promptEvidenceSentenceLimit = Math.max(1, promptEvidenceSentenceLimit);
        this.promptEvidenceMaxLength = Math.max(120, promptEvidenceMaxLength);
        this.promptTotalEvidenceMaxLength = Math.max(this.promptEvidenceMaxLength, promptTotalEvidenceMaxLength);
        this.llmEvidenceOrganizerEnabled = llmEvidenceOrganizerEnabled;
        this.llmEvidenceOrganizerMinSourceCount = Math.max(1, llmEvidenceOrganizerMinSourceCount);
        this.llmEvidenceOrganizerMinTotalLength = Math.max(400, llmEvidenceOrganizerMinTotalLength);
        this.secondPassEnabled = secondPassEnabled;
        this.secondPassLowConfidenceThreshold = clamp01(secondPassLowConfidenceThreshold);
        this.secondPassMaxQueries = Math.max(1, secondPassMaxQueries);
        this.llmQueryRewriteEnabled = llmQueryRewriteEnabled;
        this.secondPassRrfK = Math.max(1, secondPassRrfK);
        this.knowledgeRuleProfileClient = knowledgeRuleProfileClient;
        this.knowledgeChunkClient = knowledgeChunkClient;
        this.conversationHistoryService = conversationHistoryService;
        this.objectMapper = objectMapper;
    }

    public RagAnswerResponse answer(RagAnswerRequest request) {
        AnswerContext context = prepareAnswerContext(request, null);
        String answer = generateAnswer(context);
        logPhaseInfo("FINAL", "sync-answer-finished",
                "conversationId", request.conversationId(),
                "knowledgeBaseId", request.knowledgeBaseId(),
                "needHuman", context.needHuman(),
                "confidence", context.confidence(),
                "sourcesCount", context.sources().size(),
                "answerPreview", safeTrim(answer, 240));
        return new RagAnswerResponse(
                answer,
                context.sources(),
                context.answerMode(),
                context.confidence(),
                context.needHuman(),
                buildFollowUpSuggestion(context.shouldSearchKb(), context.sources().isEmpty(), context.kbLowConfidence(), context.needHuman())
        );
    }

    public void streamAnswer(RagAnswerRequest request, Consumer<RagStreamEvent> eventConsumer, Runnable completionCallback) {
        ConversationHistoryService.RagRoundPersistence round = conversationHistoryService.beginKbQaRound(request);
        String effectiveConversationId = round.conversationId();
        try {
            AnswerContext context = prepareAnswerContext(request, message -> emit(eventConsumer, new RagStreamEvent(
                    "status",
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                    message,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null
            )));
            emit(eventConsumer, new RagStreamEvent(
                    "status",
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                    context.shouldSearchKb() ? context.searchingMessage() : "未提供知识库，直接生成回答...",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null
            ));
            emit(eventConsumer, new RagStreamEvent(
                    "retrieved",
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                    context.retrievalMessage(),
                    null,
                    null,
                    context.confidence(),
                    context.needHuman(),
                    context.answerMode(),
                    context.sources()
            ));
            emit(eventConsumer, new RagStreamEvent(
                    "status",
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                    "开始调用大模型生成回答...",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null
            ));
            String answer = streamAnswerContent(request, effectiveConversationId, context, eventConsumer);
            conversationHistoryService.completeKbQaRound(
                    effectiveConversationId,
                    round.assistantMessageId(),
                    answer,
                    context.sources(),
                    context.confidence(),
                    context.needHuman()
            );
            emit(eventConsumer, new RagStreamEvent(
                    "complete",
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                    "回答生成完成。",
                    null,
                    answer,
                    context.confidence(),
                    context.needHuman(),
                    context.answerMode(),
                    context.sources()
            ));
        } catch (Exception ex) {
            conversationHistoryService.failKbQaRound(effectiveConversationId, round.assistantMessageId(), "问答失败：" + ex.getMessage());
            throw ex;
        } finally {
            completionCallback.run();
        }
    }

    private String streamAnswerContent(
            RagAnswerRequest request,
            String effectiveConversationId,
            AnswerContext context,
            Consumer<RagStreamEvent> eventConsumer
    ) {
        PromptBundle prompts = buildPromptBundle(context.question(), context.sources(), context.memory(), message -> emit(eventConsumer, new RagStreamEvent(
                "status",
                effectiveConversationId,
                request.knowledgeBaseId(),
                message,
                null,
                null,
                null,
                null,
                null,
                null
        )));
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
                                    effectiveConversationId,
                                    request.knowledgeBaseId(),
                                    "模型开始流式输出回答...",
                                    null,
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
                                effectiveConversationId,
                                request.knowledgeBaseId(),
                                null,
                                chunk,
                                null,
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
            logPhaseWarn("GEN", "stream-answer-failed-fallback-template",
                    "error", ex.getMessage(),
                    "idleTimeoutSeconds", streamIdleTimeoutSeconds,
                    "question", safeTrim(context.question(), 160));
            emit(eventConsumer, new RagStreamEvent(
                    "status",
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                    "模型流式输出失败，回退模板回答...",
                    null,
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
                    effectiveConversationId,
                    request.knowledgeBaseId(),
                null,
                chunk,
                null,
                null,
                null,
                null,
                null
            ));
        }
        return fallbackAnswer;
    }

    private AnswerContext prepareAnswerContext(RagAnswerRequest request, Consumer<String> progressConsumer) {
        String question = request.question().trim();
        boolean shouldSearchKb = StringUtils.hasText(request.knowledgeBaseId());
        KnowledgeSearchProfile profile = shouldSearchKb
                ? knowledgeRuleProfileClient.resolveProfile(request.knowledgeBaseId())
                : KnowledgeSearchProfile.defaultProfile(request.knowledgeBaseId());

        logPhaseInfo("REQ", "rag-request-start",
                "conversationId", request.conversationId(),
                "userId", request.userId(),
                "knowledgeBaseId", request.knowledgeBaseId(),
                "question", safeTrim(question, 200),
                "vectorStoreEnabled", vectorStore.isPresent(),
                "frontIndexType", profile.frontIndexType(),
                "topK", profile.topK(),
                "candidateK", profile.candidateK());
        logPhaseInfo("PLAN", "retrieval-profile-ready",
                "conversationId", request.conversationId(),
                "shouldSearchKb", shouldSearchKb,
                "mixedRuleTypes", profile.mixedRuleTypes(),
                "fileRetrievalMode", profile.fileRetrievalMode(),
                "chunkConfig", profile.chunkConfig());

        if (shouldSearchKb) {
            if (profile.mixedRuleTypes()) {
                emitProgress(progressConsumer, "步骤 1/6：准备按混合前索引规则执行首轮召回...");
            } else if (StringUtils.hasText(profile.frontIndexType())) {
                emitProgress(progressConsumer, "步骤 1/6：准备按 " + profile.frontIndexType() + " 规则执行首轮召回...");
            } else {
                emitProgress(progressConsumer, "步骤 1/6：准备执行首轮向量召回...");
            }
        }
        List<Document> retrieved = shouldSearchKb ? similaritySearchWithTimeout(question, request.conversationId(), profile) : List.of();
        if (shouldSearchKb) {
            emitProgress(progressConsumer, "步骤 2/6：首轮召回完成，命中 " + retrieved.size() + " 条候选。");
        }
        boolean secondPassUsed = false;
        Double bestScore = bestScore(retrieved);
        if (shouldTriggerSecondPass(shouldSearchKb, retrieved, bestScore)) {
            emitProgress(progressConsumer, "步骤 3/6：首轮结果不足，开始执行问题改写与二次召回...");
            List<Document> secondPassDocs = secondPassRetrieve(question, request.conversationId(), profile, progressConsumer);
            if (!secondPassDocs.isEmpty()) {
                retrieved = secondPassDocs;
                bestScore = bestScore(retrieved);
                secondPassUsed = true;
                emitProgress(progressConsumer, "步骤 4/6：二次召回完成，融合后保留 " + retrieved.size() + " 条候选。");
            } else {
                emitProgress(progressConsumer, "步骤 4/6：二次召回未补充到有效候选，继续使用现有结果。");
            }
        } else if (shouldSearchKb) {
            emitProgress(progressConsumer, "步骤 3/6：首轮召回质量可用，跳过二次召回。");
        }
        Map<String, String> parentChunkTextMap = loadParentChunkTextMap(retrieved);
        List<RagSource> sources = buildSources(retrieved, parentChunkTextMap);
        if (shouldSearchKb) {
            emitProgress(progressConsumer, "步骤 5/6：知识片段整理完成，生成可供回答的溯源来源 " + sources.size() + " 条。");
        }
        String answerMode = resolveAnswerMode(shouldSearchKb, sources);
        boolean looksLikeComplaint = containsAny(question, "投诉", "不满", "生气", "急", "马上", "立刻", "紧急");
        boolean kbLowConfidence = shouldSearchKb && !retrieved.isEmpty() && bestScore != null && bestScore < 0.40;
        boolean needHuman = looksLikeComplaint;
        double confidence = resolveConfidence(answerMode, bestScore, kbLowConfidence);

        logPhaseInfo("RECALL", "retrieval-finished",
                "conversationId", request.conversationId(),
                "retrievedCount", retrieved.size(),
                "sourcesCount", sources.size(),
                "bestScore", bestScore,
                "secondPassUsed", secondPassUsed,
                "frontIndexType", profile.frontIndexType());
        if (shouldSearchKb) {
            emitProgress(progressConsumer, "步骤 6/6：检索阶段结束，准备整理证据并生成回答。");
        }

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

        ConversationHistoryService.ChatMemoryContext memory = conversationHistoryService.buildChatMemory(
                request.conversationId(),
                request.userId()
        );

        return new AnswerContext(
                question,
                shouldSearchKb,
                sources,
                answerMode,
                confidence,
                needHuman,
                kbLowConfidence,
                searchingMessage,
                retrievalMessage,
                memory
        );
    }

    private List<Document> similaritySearchWithTimeout(String question, String conversationId, KnowledgeSearchProfile profile) {
        return similaritySearchWithTimeout(question, conversationId, profile, profile.topK(), profile.candidateK());
    }

    private List<Document> similaritySearchWithTimeout(
            String question,
            String conversationId,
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
            logPhaseWarn("RECALL", "vector-search-timeout-empty-fallback",
                    "conversationId", conversationId,
                    "timeoutSeconds", vectorSearchTimeoutSeconds,
                    "query", safeTrim(question, 160));
            return List.of();
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            logPhaseWarn("RECALL", "vector-search-execution-failed-empty-fallback",
                    "conversationId", conversationId,
                    "error", cause.getMessage(),
                    "query", safeTrim(question, 160));
            return List.of();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            logPhaseWarn("RECALL", "vector-search-interrupted-empty-fallback",
                    "conversationId", conversationId,
                    "query", safeTrim(question, 160));
            return List.of();
        } catch (Exception ex) {
            logPhaseWarn("RECALL", "vector-search-unexpected-error-empty-fallback",
                    "conversationId", conversationId,
                    "error", ex.getMessage(),
                    "query", safeTrim(question, 160));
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

    private List<Document> secondPassRetrieve(String question, String conversationId, KnowledgeSearchProfile profile, Consumer<String> progressConsumer) {
        List<String> expandedQueries = buildExpandedQueries(question, progressConsumer);
        if (expandedQueries.isEmpty()) {
            emitProgress(progressConsumer, "问题改写未生成有效检索问题，跳过二次召回。");
            return List.of();
        }
        int boostedTopK = Math.max(profile.topK(), Math.max(profile.topK() * 2, 6));
        int boostedCandidateK = Math.max(profile.candidateK(), Math.max(boostedTopK * 4, 24));
        Map<String, RankedDocument> fused = new LinkedHashMap<>();
        for (int queryIndex = 0; queryIndex < expandedQueries.size(); queryIndex++) {
            String query = expandedQueries.get(queryIndex);
            emitProgress(progressConsumer, "按第 " + (queryIndex + 1) + " 个改写问题召回：" + safeTrim(query, 80));
            List<Document> rawDocs = similaritySearchWithTimeout(query, conversationId, profile, boostedTopK, boostedCandidateK);
            List<Document> docs = deduplicateRetrievedDocuments(rawDocs, profile);
            logPhaseInfo("RECALL-2", "expanded-query-recalled",
                    "conversationId", conversationId,
                    "queryIndex", queryIndex + 1,
                    "query", safeTrim(query, 120),
                    "rawHits", rawDocs.size(),
                    "dedupHits", docs.size(),
                    "boostedTopK", boostedTopK,
                    "boostedCandidateK", boostedCandidateK);
            emitProgress(progressConsumer, "第 " + (queryIndex + 1) + " 个问题召回完成：原始命中 " + rawDocs.size() + " 条，去重后 " + docs.size() + " 条。");
            for (int rank = 0; rank < docs.size(); rank++) {
                final int currentRank = rank;
                Document doc = docs.get(rank);
                String key = buildRetrievalKey(doc);
                fused.compute(key, (ignored, existing) -> mergeRankedDocument(existing, doc, currentRank));
            }
        }
        emitProgress(progressConsumer, "正在融合多问题召回结果并按相关度重排...");
        List<Document> docs = fused.values().stream()
                .sorted(Comparator.comparing(RankedDocument::fusedScore).reversed()
                        .thenComparing(item -> item.bestVectorScore() == null ? Double.NEGATIVE_INFINITY : item.bestVectorScore(),
                                Comparator.reverseOrder()))
                .limit(profile.topK())
                .map(RankedDocument::document)
                .toList();
        emitProgress(progressConsumer, "多问题召回融合完成，进入最终去重。");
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

    private List<String> buildExpandedQueries(String question, Consumer<String> progressConsumer) {
        List<String> llmQueries = rewriteQueriesByLlm(question, progressConsumer);
        if (!llmQueries.isEmpty()) {
            return llmQueries;
        }
        emitProgress(progressConsumer, "问题改写模型未返回有效结果，回退规则改写。");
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

    private List<String> rewriteQueriesByLlm(String question, Consumer<String> progressConsumer) {
        if (!llmQueryRewriteEnabled || !StringUtils.hasText(question)) {
            return List.of();
        }
        emitProgress(progressConsumer, "正在调用模型生成二次召回问题...");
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
                emitProgress(progressConsumer, "问题改写完成，生成 " + parsed.size() + " 个检索问题。");
                return parsed;
            }
            emitProgress(progressConsumer, "问题改写结果为空，准备回退规则改写。");
        } catch (Exception ex) {
            logPhaseWarn("REWRITE", "llm-query-rewrite-failed-rule-fallback",
                    "error", ex.getMessage(),
                    "question", safeTrim(question, 160));
            emitProgress(progressConsumer, "问题改写失败，准备回退规则改写。");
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
        } catch (Exception ex) {
            log.warn("[RagAgentService] 二次检索查询改写结果解析失败，降级为空查询 raw={}", safeTrim(raw, 300), ex);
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

    private String generateAnswer(AnswerContext context) {
        PromptBundle prompts = buildPromptBundle(context.question(), context.sources(), context.memory(), null);
        try {
            String answer = callModelWithTimeout(prompts.systemPrompt(), prompts.userPrompt());
            if (StringUtils.hasText(answer)) {
                return answer.trim();
            }
        } catch (Exception ex) {
            logPhaseWarn("GEN", "llm-answer-failed-template-fallback",
                    "error", ex.getMessage(),
                    "question", safeTrim(context.question(), 160));
        }
        return buildTemplateFallback(context.question(), context.sources());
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

    private PromptBundle buildPromptBundle(
            String question,
            List<RagSource> sources,
            ConversationHistoryService.ChatMemoryContext memory,
            Consumer<String> progressConsumer
    ) {
        String systemPrompt;
        String userPrompt;
        String memoryPrompt = buildMemoryPrompt(memory);
        if (sources == null || sources.isEmpty()) {
            systemPrompt = """
                    你是企业智能客服助手。
                    当前知识库没有检索到可用片段，请直接基于你的通用知识回答用户问题。
                    要求：
                    1. 用中文简洁回答。
                    2. 不要假装引用了知识库。
                    3. 如果问题依赖企业内部制度、流程或实时信息，而你无法确认，就明确说明并提示用户补充资料或转人工。
                    4. 优先使用自然语言段落或编号列表回答，不要输出 Markdown 表格，不要输出 HTML 标签。
                    5. 会话记忆只用于理解上下文和指代；当前用户问题优先级最高。
                    """;
            userPrompt = memoryPrompt + "用户问题：\n" + question;
        } else {
            String kbContext = buildPromptEvidenceContext(question, sources, progressConsumer);
            systemPrompt = """
                    你是企业智能客服助手。
                    请优先基于提供的知识库证据回答，不要脱离上下文臆造企业内部规则。
                    要求：
                    1. 用中文简洁回答。
                    2. 如果知识证据足够，直接给出明确答案。
                    3. 如果知识证据不足以支持确定结论，要明确说明依据不足，再给出谨慎建议。
                    4. 不要编造不存在的制度、金额、联系人或系统地址。
                    5. 优先使用自然语言段落或编号列表回答，不要输出 Markdown 表格，不要输出 HTML 标签。
                    6. 优先综合证据结论，不要逐字复述整段原文。
                    7. 会话记忆只用于理解上下文和指代；涉及企业规则、金额、流程时必须以知识库证据为准。
                    """;
            userPrompt = memoryPrompt + "用户问题：\n" + question + "\n\n知识库证据：\n" + kbContext;
        }
        return new PromptBundle(systemPrompt, userPrompt);
    }

    private String buildMemoryPrompt(ConversationHistoryService.ChatMemoryContext memory) {
        if (memory == null || !memory.hasMemory()) {
            return "";
        }
        StringBuilder prompt = new StringBuilder("会话记忆（仅用于理解上下文，不可替代当前问题或知识库证据）：\n");
        if (!memory.recentTurns().isEmpty()) {
            prompt.append("最近对话：\n");
            memory.recentTurns().stream()
                    .filter(turn -> StringUtils.hasText(turn.content()))
                    .limit(8)
                    .forEach(turn -> prompt
                            .append("- ")
                            .append(StringUtils.hasText(turn.role()) ? turn.role().trim() : "UNKNOWN")
                            .append(": ")
                            .append(safeTrim(turn.content(), 180))
                            .append("\n"));
        }
        if (StringUtils.hasText(memory.longTermMemory())) {
            prompt.append("长期摘要：").append(safeTrim(memory.longTermMemory(), 360)).append("\n");
        }
        return prompt.append("\n").toString();
    }

    private String buildPromptEvidenceContext(String question, List<RagSource> sources, Consumer<String> progressConsumer) {
        List<RagSource> promptSources = limitSourcesForPrompt(sources);
        if (promptSources.isEmpty()) {
            return "";
        }
        String llmOrganized = organizePromptEvidenceByLlm(question, promptSources, progressConsumer);
        if (StringUtils.hasText(llmOrganized)) {
            return llmOrganized;
        }
        emitProgress(progressConsumer, "正在压缩知识证据，准备生成回答...");
        List<String> evidenceBlocks = new ArrayList<>();
        int totalLength = 0;
        for (int i = 0; i < promptSources.size(); i++) {
            RagSource source = promptSources.get(i);
            String evidence = compressSourceForPrompt(question, source.chunkText());
            if (!StringUtils.hasText(evidence)) {
                continue;
            }
            StringBuilder block = new StringBuilder()
                    .append("[证据").append(evidenceBlocks.size() + 1).append("]\n")
                    .append("来源：").append(StringUtils.hasText(source.sourceName()) ? source.sourceName() : "未命名知识片段");
            if (source.pageNo() != null) {
                block.append("（页码 ").append(source.pageNo()).append("）");
            }
            block.append("\n相关内容：\n").append(evidence);
            String text = block.toString();
            if (!evidenceBlocks.isEmpty() && totalLength + text.length() > promptTotalEvidenceMaxLength) {
                break;
            }
            evidenceBlocks.add(text);
            totalLength += text.length();
            if (totalLength >= promptTotalEvidenceMaxLength) {
                break;
            }
        }
        return evidenceBlocks.isEmpty()
                ? "（未提取到有效证据，请谨慎回答）"
                : String.join("\n\n", evidenceBlocks);
    }

    private String organizePromptEvidenceByLlm(String question, List<RagSource> promptSources, Consumer<String> progressConsumer) {
        if (!shouldUseLlmEvidenceOrganizer(promptSources)) {
            return null;
        }
        try {
            int totalLength = promptSources.stream()
                    .map(RagSource::chunkText)
                    .filter(StringUtils::hasText)
                    .mapToInt(String::length)
                    .sum();
            logPhaseInfo("EVIDENCE", "llm-evidence-organizer-start",
                    "sources", promptSources.size(),
                    "totalLength", totalLength,
                    "question", safeTrim(question, 160));
            emitProgress(progressConsumer, "正在调用模型整理知识证据...");
            String systemPrompt = """
                    你是知识库证据整理器。
                    你的任务不是回答问题，而是从候选知识片段中抽取与用户问题直接相关的关键证据。
                    规则：
                    1. 只保留和问题直接相关的证据。
                    2. 每个来源最多提取 4 到 6 条短证据。
                    3. 证据尽量忠于原文，可以做极轻微压缩，但不要改写原意。
                    4. 不要输出结论，不要解释，不要回答问题。
                    5. 返回严格 JSON，格式为：
                       {"evidences":[{"sourceIndex":1,"bullets":["证据1","证据2"]}]}
                    6. 如果某个来源与问题无关，不要输出它。
                    """;
            String userPrompt = "用户问题：\n" + question + "\n\n候选来源：\n" + buildEvidenceOrganizerInput(promptSources);
            logPhaseInfo("EVIDENCE", "证据整理请求已发出",
                    "来源数", promptSources.size(),
                    "用户提示词长度", userPrompt.length(),
                    "问题", safeTrim(question, 160));
            String raw = callModelWithTimeout(systemPrompt, userPrompt);
            logPhaseInfo("EVIDENCE", "证据整理模型已返回",
                    "原始返回长度", raw == null ? 0 : raw.length(),
                    "原始返回预览", safeTrim(raw, 200),
                    "问题", safeTrim(question, 160));
            String json = extractJsonObject(raw);
            JsonNode root = objectMapper.readTree(json);
            JsonNode evidences = root.path("evidences");
            logPhaseInfo("EVIDENCE", "证据整理结果已解析",
                    "证据节点数量", evidences.isArray() ? evidences.size() : 0,
                    "问题", safeTrim(question, 160));
            if (!evidences.isArray() || evidences.isEmpty()) {
                logPhaseInfo("EVIDENCE", "llm-evidence-organizer-empty-rule-fallback",
                        "sources", promptSources.size(),
                        "question", safeTrim(question, 160));
                emitProgress(progressConsumer, "证据整理未返回有效结果，回退规则压缩...");
                return null;
            }
            List<String> blocks = new ArrayList<>();
            int outputLength = 0;
            for (JsonNode evidenceNode : evidences) {
                int sourceIndex = evidenceNode.path("sourceIndex").asInt(-1);
                if (sourceIndex < 1 || sourceIndex > promptSources.size()) {
                    continue;
                }
                RagSource source = promptSources.get(sourceIndex - 1);
                JsonNode bullets = evidenceNode.path("bullets");
                if (!bullets.isArray() || bullets.isEmpty()) {
                    continue;
                }
                List<String> lines = new ArrayList<>();
                for (JsonNode bullet : bullets) {
                    String text = normalizeSpaces(bullet.asText(""));
                    if (!StringUtils.hasText(text)) {
                        continue;
                    }
                    lines.add("- " + safeTrim(text, promptEvidenceMaxLength));
                    if (lines.size() >= promptEvidenceSentenceLimit) {
                        break;
                    }
                }
                if (lines.isEmpty()) {
                    continue;
                }
                StringBuilder block = new StringBuilder()
                        .append("[证据").append(blocks.size() + 1).append("]\n")
                        .append("来源：").append(StringUtils.hasText(source.sourceName()) ? source.sourceName() : "未命名知识片段");
                if (source.pageNo() != null) {
                    block.append("（页码 ").append(source.pageNo()).append("）");
                }
                block.append("\n相关内容：\n").append(String.join("\n", lines));
                String text = block.toString();
                if (!blocks.isEmpty() && outputLength + text.length() > promptTotalEvidenceMaxLength) {
                    break;
                }
                blocks.add(text);
                outputLength += text.length();
                if (outputLength >= promptTotalEvidenceMaxLength) {
                    break;
                }
            }
            if (!blocks.isEmpty()) {
                logPhaseInfo("EVIDENCE", "llm-evidence-organizer-finished",
                        "sources", promptSources.size(),
                        "outputBlocks", blocks.size(),
                        "outputLength", outputLength,
                        "question", safeTrim(question, 160));
                emitProgress(progressConsumer, "知识证据整理完成，开始生成回答...");
                return String.join("\n\n", blocks);
            }
        } catch (Exception ex) {
            logPhaseWarn("EVIDENCE", "llm-evidence-organizer-failed-rule-fallback",
                    "error", ex.getMessage(),
                    "question", safeTrim(question, 160));
            emitProgress(progressConsumer, "证据整理失败，回退规则压缩...");
        }
        return null;
    }

    private boolean shouldUseLlmEvidenceOrganizer(List<RagSource> promptSources) {
        if (!llmEvidenceOrganizerEnabled || promptSources == null || promptSources.isEmpty()) {
            return false;
        }
        if (promptSources.size() < llmEvidenceOrganizerMinSourceCount) {
            return false;
        }
        int totalLength = promptSources.stream()
                .map(RagSource::chunkText)
                .filter(StringUtils::hasText)
                .mapToInt(String::length)
                .sum();
        return totalLength >= llmEvidenceOrganizerMinTotalLength;
    }

    private String buildEvidenceOrganizerInput(List<RagSource> promptSources) {
        List<String> lines = new ArrayList<>();
        int sourceTextLimit = promptSourceChunkMaxLength > 0
                ? Math.max(promptSourceChunkMaxLength, promptEvidenceMaxLength)
                : Math.max(promptEvidenceMaxLength * 3, 1200);
        for (int i = 0; i < promptSources.size(); i++) {
            RagSource source = promptSources.get(i);
            lines.add("[" + (i + 1) + "] 来源：" + (StringUtils.hasText(source.sourceName()) ? source.sourceName() : "未命名知识片段"));
            lines.add(trimForPrompt(safeTrim(source.chunkText(), sourceTextLimit)));
            lines.add("");
        }
        return String.join("\n", lines);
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

    private String compressSourceForPrompt(String question, String chunkText) {
        String sourceText = trimForPrompt(chunkText);
        if (!StringUtils.hasText(sourceText)) {
            return "";
        }
        List<String> sentences = splitIntoSentences(sourceText);
        if (sentences.isEmpty()) {
            return "- " + safeTrim(sourceText, promptEvidenceMaxLength);
        }
        List<String> queryTerms = buildQueryTerms(question);
        List<Integer> selectedIndexes = selectRelevantSentenceIndexes(question, queryTerms, sentences);
        StringBuilder out = new StringBuilder();
        int used = 0;
        for (Integer index : selectedIndexes) {
            if (index == null || index < 0 || index >= sentences.size()) {
                continue;
            }
            String sentence = sentences.get(index).trim();
            if (!StringUtils.hasText(sentence)) {
                continue;
            }
            String bullet = "- " + sentence;
            int nextLength = used + bullet.length() + (out.isEmpty() ? 0 : 1);
            if (nextLength > promptEvidenceMaxLength && !out.isEmpty()) {
                break;
            }
            if (!out.isEmpty()) {
                out.append('\n');
            }
            if (nextLength > promptEvidenceMaxLength) {
                out.append("- ").append(safeTrim(sentence, Math.max(40, promptEvidenceMaxLength - used - 2)));
                break;
            }
            out.append(bullet);
            used = out.length();
        }
        if (out.isEmpty()) {
            return "- " + safeTrim(sourceText, promptEvidenceMaxLength);
        }
        return out.toString();
    }

    private List<Integer> selectRelevantSentenceIndexes(String question, List<String> queryTerms, List<String> sentences) {
        List<SentenceScore> scored = new ArrayList<>();
        for (int i = 0; i < sentences.size(); i++) {
            String sentence = sentences.get(i);
            int score = scoreSentence(question, queryTerms, sentence);
            if (score > 0) {
                scored.add(new SentenceScore(i, score));
            }
        }
        if (scored.isEmpty()) {
            int limit = Math.min(promptEvidenceSentenceLimit, sentences.size());
            List<Integer> fallback = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) {
                fallback.add(i);
            }
            return fallback;
        }
        scored.sort(Comparator
                .comparingInt(SentenceScore::score).reversed()
                .thenComparingInt(SentenceScore::index));
        LinkedHashSet<Integer> selected = new LinkedHashSet<>();
        for (SentenceScore item : scored) {
            if (selected.size() >= promptEvidenceSentenceLimit) {
                break;
            }
            selected.add(item.index());
        }
        return selected.stream().sorted().toList();
    }

    private int scoreSentence(String question, List<String> queryTerms, String sentence) {
        if (!StringUtils.hasText(sentence)) {
            return 0;
        }
        String normalizedSentence = normalizeForMatch(sentence);
        String normalizedQuestion = normalizeForMatch(question);
        int score = 0;
        if (StringUtils.hasText(normalizedQuestion) && normalizedSentence.contains(normalizedQuestion)) {
            score += 8;
        }
        for (String term : queryTerms) {
            if (!StringUtils.hasText(term)) {
                continue;
            }
            if (normalizedSentence.contains(term)) {
                score += term.length() >= 4 ? 4 : 2;
            }
        }
        return score;
    }

    private List<String> buildQueryTerms(String question) {
        String normalized = normalizeForMatch(question);
        if (!StringUtils.hasText(normalized)) {
            return List.of();
        }
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        if (normalized.length() >= 2) {
            terms.add(normalized);
        }
        String[] parts = normalized.split("[\\s,，。！？；;：、】【（）()《》“”‘’、]+");
        for (String part : parts) {
            String value = part == null ? "" : part.trim();
            if (!StringUtils.hasText(value)) {
                continue;
            }
            if (QUERY_STOP_TERMS.contains(value)) {
                continue;
            }
            if (value.length() >= 2) {
                terms.add(value);
            }
        }
        return terms.stream().limit(8).toList();
    }

    private List<String> splitIntoSentences(String text) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        List<String> sentences = new ArrayList<>();
        String[] parts = text.replace("\r\n", "\n").split("(?<=[。！？；!?;\\n])");
        for (String part : parts) {
            String sentence = part == null ? "" : part.trim();
            if (StringUtils.hasText(sentence)) {
                sentences.add(sentence);
            }
        }
        return sentences;
    }

    private String normalizeForMatch(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String value = text;
        for (String prefix : QUERY_PREFIX_PATTERNS) {
            if (value.startsWith(prefix)) {
                value = value.substring(prefix.length()).trim();
            }
        }
        for (String suffix : QUERY_SUFFIX_PATTERNS) {
            if (value.endsWith(suffix)) {
                value = value.substring(0, value.length() - suffix.length()).trim();
            }
        }
        return value.replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("\\s+", " ")
                .replaceAll("[`'\"“”‘’<>【】\\[\\]|]+", "")
                .trim()
                .toLowerCase();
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

    private String resolveAnswerMode(boolean shouldSearchKb, List<RagSource> sources) {
        if (!shouldSearchKb) {
            return ANSWER_MODE_LLM_ONLY;
        }
        if (sources == null || sources.isEmpty()) {
            return ANSWER_MODE_KB_MISS_LLM_FALLBACK;
        }
        return ANSWER_MODE_KB_HIT;
    }

    private double resolveConfidence(String answerMode, Double bestScore, boolean kbLowConfidence) {
        if (ANSWER_MODE_KB_HIT.equals(answerMode)) {
            if (bestScore != null) {
                return clamp01(bestScore);
            }
            return kbLowConfidence ? 0.45 : 0.70;
        }
        if (ANSWER_MODE_KB_MISS_LLM_FALLBACK.equals(answerMode)) {
            return 0.35;
        }
        return 0.62;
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

    private static void emitProgress(Consumer<String> progressConsumer, String message) {
        if (progressConsumer != null && StringUtils.hasText(message)) {
            progressConsumer.accept(message);
        }
    }

    private static void logPhaseInfo(String phase, String event, Object... kvPairs) {
        log.info(buildPhaseLog(phase, event, kvPairs));
    }

    private static void logPhaseWarn(String phase, String event, Object... kvPairs) {
        log.warn(buildPhaseLog(phase, event, kvPairs));
    }

    private static String buildPhaseLog(String phase, String event, Object... kvPairs) {
        StringBuilder out = new StringBuilder("[RagAgent][")
                .append(toPhaseLabel(phase))
                .append("] ")
                .append(toEventLabel(event));
        if (kvPairs != null && kvPairs.length > 0) {
            for (int i = 0; i + 1 < kvPairs.length; i += 2) {
                Object key = kvPairs[i];
                Object value = kvPairs[i + 1];
                out.append(' ')
                        .append(toFieldLabel(key == null ? null : String.valueOf(key)))
                        .append('=')
                        .append(value == null ? "null" : value);
            }
        }
        return out.toString();
    }

    private static String toPhaseLabel(String phase) {
        return switch (phase) {
            case "REQ" -> "请求";
            case "PLAN" -> "计划";
            case "RECALL" -> "召回";
            case "RECALL-2" -> "二次召回";
            case "REWRITE" -> "问题改写";
            case "EVIDENCE" -> "证据整理";
            case "GEN" -> "回答生成";
            case "FINAL" -> "完成";
            default -> phase;
        };
    }

    private static String toEventLabel(String event) {
        return switch (event) {
            case "rag-request-start" -> "问答请求开始";
            case "retrieval-profile-ready" -> "检索配置已确定";
            case "retrieval-finished" -> "检索完成";
            case "vector-search-timeout-empty-fallback" -> "向量检索超时，降级为空结果";
            case "vector-search-execution-failed-empty-fallback" -> "向量检索失败，降级为空结果";
            case "vector-search-interrupted-empty-fallback" -> "向量检索被中断，降级为空结果";
            case "vector-search-unexpected-error-empty-fallback" -> "向量检索异常，降级为空结果";
            case "expanded-query-recalled" -> "改写问题召回完成";
            case "llm-query-rewrite-failed-rule-fallback" -> "模型问题改写失败，回退规则改写";
            case "llm-answer-failed-template-fallback" -> "模型回答失败，回退模板回答";
            case "llm-evidence-organizer-start" -> "模型证据整理开始";
            case "llm-evidence-organizer-empty-rule-fallback" -> "模型证据整理无有效结果，回退规则压缩";
            case "llm-evidence-organizer-finished" -> "模型证据整理完成";
            case "llm-evidence-organizer-failed-rule-fallback" -> "模型证据整理失败，回退规则压缩";
            case "stream-answer-failed-fallback-template" -> "流式回答失败，回退模板回答";
            case "sync-answer-finished" -> "同步问答完成";
            default -> event;
        };
    }

    private static String toFieldLabel(String field) {
        if (!StringUtils.hasText(field)) {
            return "字段";
        }
        return switch (field) {
            case "conversationId" -> "会话ID";
            case "userId" -> "用户ID";
            case "knowledgeBaseId" -> "知识库ID";
            case "question" -> "问题";
            case "query" -> "检索问题";
            case "queryIndex" -> "问题序号";
            case "vectorStoreEnabled" -> "向量库启用";
            case "frontIndexType" -> "前索引类型";
            case "topK" -> "召回数量";
            case "candidateK" -> "候选数量";
            case "shouldSearchKb" -> "是否检索知识库";
            case "mixedRuleTypes" -> "是否混合规则";
            case "fileRetrievalMode" -> "文件检索模式";
            case "chunkConfig" -> "分片配置";
            case "retrievedCount" -> "命中候选数";
            case "sourcesCount" -> "溯源条数";
            case "bestScore" -> "最高分";
            case "secondPassUsed" -> "是否使用二次召回";
            case "timeoutSeconds" -> "超时秒数";
            case "idleTimeoutSeconds" -> "流空闲超时秒数";
            case "error" -> "异常信息";
            case "rawHits" -> "原始命中数";
            case "dedupHits" -> "去重后命中数";
            case "boostedTopK" -> "放宽召回数量";
            case "boostedCandidateK" -> "放宽候选数量";
            case "needHuman" -> "是否转人工";
            case "confidence" -> "置信度";
            case "answerPreview" -> "回答预览";
            case "sources" -> "来源数";
            case "totalLength" -> "总文本长度";
            case "outputBlocks" -> "输出证据块数";
            case "outputLength" -> "输出文本长度";
            default -> field;
        };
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
        } catch (Exception ex) {
            log.debug("[RagAgentService] 整数解析失败 value={}", value, ex);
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

    private record SentenceScore(int index, int score) {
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
            String answerMode,
            double confidence,
            boolean needHuman,
            boolean kbLowConfidence,
            String searchingMessage,
            String retrievalMessage,
            ConversationHistoryService.ChatMemoryContext memory
    ) {
    }
}
