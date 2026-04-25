package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.sn.platform.ai.internal.config.RouterSemanticProperties;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.IntentType;
import org.sn.platform.ai.internal.dto.NextAction;
import org.sn.platform.ai.internal.dto.RouteResult;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Service;

/**
 * 基于 Embedding 的语义意图分类器：
 * <p>
 * 1) 预先为每个意图准备一些“示例语句”（中文，贴近业务）
 * 2) 用 EmbeddingModel 把示例语句转成向量，取均值作为该意图的“中心向量”
 * 3) 请求时对用户输入做向量化，计算与各意图中心向量的余弦相似度
 * 4) 超过阈值则命中该意图，否则返回 empty 让上层走兜底逻辑
 * <p>
 * 优点：成本低、稳定、可解释（reason 可写相似度）。
 * 缺点：需要维护示例语句；边界意图可能需要 LLM 兜底。
 */
@Service
@ConditionalOnBean(EmbeddingModel.class)
public class EmbeddingIntentClassifier implements SemanticIntentClassifier {

    private final EmbeddingModel embeddingModel;
    private final RouterSemanticProperties props;
    private final Map<IntentType, float[]> centroidByIntent;

    public EmbeddingIntentClassifier(EmbeddingModel embeddingModel, RouterSemanticProperties props) {
        this.embeddingModel = embeddingModel;
        this.props = props;
        this.centroidByIntent = buildCentroids();
    }

    @Override
    public Optional<RouteResult> classify(ChatInput input) {
        String text = input.content() == null ? "" : input.content().trim();
        if (text.isBlank()) {
            return Optional.empty();
        }

        float[] query = embedOne(text);
        double bestSim = -1.0;
        IntentType best = null;
        for (var entry : centroidByIntent.entrySet()) {
            double sim = cosine(query, entry.getValue());
            if (sim > bestSim) {
                bestSim = sim;
                best = entry.getKey();
            }
        }

        if (best == null) {
            return Optional.empty();
        }

        // 这里把余弦相似度（通常 0~1）映射为 0~1 的置信度；并用阈值控制是否触发。
        double confidence = clamp01(bestSim);
        if (confidence < props.getSimilarityThreshold()) {
            return Optional.empty();
        }

        return Optional.of(toRouteResult(best, confidence, "Embedding semantic match, cosine=" + String.format("%.3f", bestSim), text));
    }

    private Map<IntentType, float[]> buildCentroids() {
        Map<IntentType, List<String>> examples = new EnumMap<>(IntentType.class);
        examples.put(IntentType.HUMAN_HANDOFF, List.of(
                "我要转人工",
                "给我找人工客服",
                "我要人工处理",
                "这件事需要人工跟进",
                "我要联系人工顾问"
        ));
        examples.put(IntentType.EXPENSE_REIMBURSEMENT, List.of(
                "我要报销差旅费",
                "报账流程怎么走",
                "发票怎么上传报销",
                "费用报销单怎么填",
                "我要提交报销单"
        ));
        examples.put(IntentType.GROUP_DISCUSSION, List.of(
                "帮我拉个讨论组",
                "需要建个群讨论一下",
                "拉群把相关同事叫进来",
                "开个群聊一起推进",
                "建议建群讨论"
        ));
        examples.put(IntentType.GENERAL_QA, List.of(
                "请介绍一下公司报销制度",
                "知识库里有没有相关说明",
                "这个流程的规则是什么",
                "我想查一下某个问题的答案"
        ));

        Map<IntentType, float[]> centroids = new EnumMap<>(IntentType.class);
        for (var entry : examples.entrySet()) {
            centroids.put(entry.getKey(), centroid(entry.getValue()));
        }
        return centroids;
    }

    private float[] centroid(List<String> texts) {
        List<String> inputs = texts.stream().filter(s -> s != null && !s.isBlank()).toList();
        EmbeddingResponse resp = embeddingModel.embedForResponse(inputs);
        List<Embedding> embeddings = resp.getResults();
        if (embeddings == null || embeddings.isEmpty()) {
            return new float[0];
        }
        int dim = embeddings.getFirst().getOutput().length;
        float[] sum = new float[dim];
        for (Embedding e : embeddings) {
            float[] v = e.getOutput();
            for (int i = 0; i < dim; i++) {
                sum[i] += v[i];
            }
        }
        for (int i = 0; i < dim; i++) {
            sum[i] /= embeddings.size();
        }
        return sum;
    }

    private float[] embedOne(String text) {
        EmbeddingResponse resp = embeddingModel.embedForResponse(List.of(text));
        List<Embedding> embeddings = resp.getResults();
        if (embeddings == null || embeddings.isEmpty()) {
            return new float[0];
        }
        return embeddings.getFirst().getOutput();
    }

    private static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || b.length == 0 || a.length != b.length) {
            return -1.0;
        }
        double dot = 0.0;
        double na = 0.0;
        double nb = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            na += (double) a[i] * a[i];
            nb += (double) b[i] * b[i];
        }
        if (na == 0.0 || nb == 0.0) {
            return -1.0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    private static double clamp01(double v) {
        if (v < 0.0) return 0.0;
        if (v > 1.0) return 1.0;
        return v;
    }

    private static RouteResult toRouteResult(IntentType intent, double confidence, String reason, String text) {
        return switch (intent) {
            case HUMAN_HANDOFF -> new RouteResult(IntentType.HUMAN_HANDOFF, confidence, reason, List.of(), NextAction.CREATE_HUMAN_TICKET);
            case GROUP_DISCUSSION -> new RouteResult(IntentType.GROUP_DISCUSSION, confidence, reason, List.of("topic"), NextAction.SUGGEST_GROUP_DISCUSSION);
            case EXPENSE_REIMBURSEMENT -> {
                List<String> required = new ArrayList<>();
                if (!text.contains("发票") || !text.contains("金额")) {
                    required.add("invoice");
                    required.add("amount");
                }
                yield new RouteResult(IntentType.EXPENSE_REIMBURSEMENT, confidence, reason, required, NextAction.START_EXPENSE_FLOW);
            }
            case GENERAL_QA -> new RouteResult(IntentType.GENERAL_QA, confidence, reason, List.of(), NextAction.ANSWER_WITH_RAG);
        };
    }
}
