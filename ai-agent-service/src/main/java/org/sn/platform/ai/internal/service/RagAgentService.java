package org.sn.platform.ai.internal.service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.sn.platform.ai.internal.dto.RagAnswerRequest;
import org.sn.platform.ai.internal.dto.RagAnswerResponse;
import org.sn.platform.ai.internal.dto.RagSource;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import static org.sn.platform.ai.internal.service.VectorIndexService.META_DIRECTORY_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_DOCUMENT_ID;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_PAGE_NO;
import static org.sn.platform.ai.internal.service.VectorIndexService.META_SOURCE_NAME;

@Service
public class RagAgentService {

    /**
     * 向量库（Milvus）。
     * <p>
     * 如果你没有启动 Milvus，或把 `spring.ai.vectorstore.type` 配成 `none`，则这里为空，
     * RAG 会自动降级为占位答案（便于前后端联调，不阻塞主流程）。
     */
    private final Optional<VectorStore> vectorStore;

    public RagAgentService(Optional<VectorStore> vectorStore) {
        this.vectorStore = vectorStore;
    }

    public RagAnswerResponse answer(RagAnswerRequest request) {
        String question = request.question().trim();

        // 第一步：向量检索（Milvus）。如果未启用向量库，则走占位实现。
        List<Document> retrieved = vectorStore
                .map(store -> store.similaritySearch(SearchRequest.builder().query(question).topK(4).build()))
                .orElse(List.of());

        List<RagSource> sources = retrieved.isEmpty()
                ? List.of(new RagSource("MVP-KB-Stub", "向量库未启用或未命中内容：请先完成索引入库，再进行语义检索。", null, null, null))
                : retrieved.stream().map(this::toSource).toList();

        // 兜底规则（方案文档 8.4 / 9.2）：召回不足/置信度低时不要强答，优先建议转人工。
        boolean looksLikeComplaint = containsAny(question, "投诉", "不满", "生气", "急", "马上", "立刻", "紧急");
        boolean tooShort = question.length() < 6;
        Double bestScore = bestScore(retrieved);
        boolean lowConfidence = retrieved.isEmpty() || (bestScore != null && bestScore < 0.40);
        boolean needHuman = looksLikeComplaint || tooShort || lowConfidence;

        // 第二步：回答生成（MVP 先做“基于检索片段的可解释答复模板”，后续再接入 chat 大模型）。
        String contextPreview = retrieved.isEmpty()
                ? "（未检索到有效片段）"
                : retrieved.stream()
                .limit(3)
                .map(d -> "- " + safeTrim(d.getText(), 180))
                .collect(Collectors.joining("\n"));

        String answer = "（MVP）我先基于向量检索命中的知识片段给出可解释答复。\n"
                + "问题：" + question + "\n\n"
                + "命中片段：\n" + contextPreview + "\n\n"
                + "说明：当前尚未接入大模型生成，后续会替换为“检索策略选择 -> 向量召回 -> rerank -> 压缩 -> LLM 生成 -> 溯源输出”。"
                + (needHuman ? "\n\n建议：该问题更适合人工顾问介入处理（或请你补充更多信息）。" : "");

        double confidence = bestScore != null ? clamp01(bestScore) : (needHuman ? 0.35 : 0.55);
        return new RagAnswerResponse(
                answer,
                sources,
                confidence,
                needHuman,
                needHuman ? "你可以补充更多背景或直接转人工。" : "如果你能补充更多业务上下文（时间、部门、单据类型等），回答会更准确。"
        );
    }

    private RagSource toSource(Document doc) {
        String sourceName = asString(doc.getMetadata().get(META_SOURCE_NAME));
        String directoryId = asString(doc.getMetadata().get(META_DIRECTORY_ID));
        String documentId = asString(doc.getMetadata().get(META_DOCUMENT_ID));
        Integer pageNo = asInt(doc.getMetadata().get(META_PAGE_NO));
        return new RagSource(sourceName, doc.getText(), directoryId, documentId, pageNo);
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
}

