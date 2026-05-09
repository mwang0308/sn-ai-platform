package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Collectors;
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

    private final Optional<VectorStore> vectorStore;
    private final int vectorSearchTimeoutSeconds;
    private final ChatClient chatClient;
    private final int llmTimeoutSeconds;
    private final int promptSourceLimit;
    private final int promptSourceChunkMaxLength;
    private final KnowledgeRuleProfileClient knowledgeRuleProfileClient;

    public RagAgentService(
            Optional<VectorStore> vectorStore,
            ChatClient.Builder chatClientBuilder,
            @Value("${sn.ai.rag.vector-search-timeout-seconds:6}") int vectorSearchTimeoutSeconds,
            @Value("${sn.ai.rag.llm-timeout-seconds:20}") int llmTimeoutSeconds,
            @Value("${sn.ai.rag.prompt-source-limit:0}") int promptSourceLimit,
            @Value("${sn.ai.rag.prompt-source-chunk-max-length:0}") int promptSourceChunkMaxLength,
            KnowledgeRuleProfileClient knowledgeRuleProfileClient
    ) {
        this.vectorStore = vectorStore;
        this.chatClient = chatClientBuilder.build();
        this.vectorSearchTimeoutSeconds = Math.max(1, vectorSearchTimeoutSeconds);
        this.llmTimeoutSeconds = Math.max(1, llmTimeoutSeconds);
        this.promptSourceLimit = promptSourceLimit;
        this.promptSourceChunkMaxLength = promptSourceChunkMaxLength;
        this.knowledgeRuleProfileClient = knowledgeRuleProfileClient;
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

        String answer = generateAnswer(context.question(), context.sources());
        for (String chunk : splitAnswerForSse(answer)) {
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
        List<RagSource> sources = buildSources(retrieved);
        Double bestScore = bestScore(retrieved);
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
            retrievalMessage = "知识库未命中有效片段，开始基于通用能力补全回答。";
        } else if (profile.mixedRuleTypes()) {
            retrievalMessage = "已按混合前索引规则命中知识片段，开始润色回答。";
        } else if (StringUtils.hasText(profile.frontIndexType())) {
            retrievalMessage = "已按前索引规则 " + profile.frontIndexType() + " 命中知识片段，开始润色回答。";
        } else {
            retrievalMessage = "已命中知识片段，开始润色回答。";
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
        if (vectorStore.isEmpty()) {
            return List.of();
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = executor.submit(() -> {
                List<Document> candidates = vectorStore.get().similaritySearch(
                        SearchRequest.builder()
                                .query(question)
                                .topK(Math.max(profile.candidateK(), profile.topK()))
                                .build()
                );
                return filterRetrievedDocuments(candidates, profile);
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

    private List<Document> filterRetrievedDocuments(List<Document> candidates, KnowledgeSearchProfile profile) {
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
            if (filtered.size() >= profile.topK()) {
                break;
            }
        }
        return filtered;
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

    private record PromptBundle(String systemPrompt, String userPrompt) {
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
