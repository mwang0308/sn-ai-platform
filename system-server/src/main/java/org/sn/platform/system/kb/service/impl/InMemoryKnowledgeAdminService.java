package org.sn.platform.system.kb.service.impl;

import org.sn.platform.system.kb.dto.ChunkPreviewRequest;
import org.sn.platform.system.kb.dto.ChunkPreviewResponse;
import org.sn.platform.system.kb.dto.ChunkRuleType;
import org.sn.platform.system.kb.dto.CreateDirectoryRequest;
import org.sn.platform.system.kb.dto.DirectoryDto;
import org.sn.platform.system.kb.dto.DocumentPublishRequest;
import org.sn.platform.system.kb.dto.DocumentPublishResponse;
import org.sn.platform.system.kb.dto.DocumentSaveRequest;
import org.sn.platform.system.kb.dto.DocumentSaveResponse;
import org.sn.platform.system.kb.dto.DocumentUploadRequest;
import org.sn.platform.system.kb.dto.DocumentUploadResponse;
import org.sn.platform.system.kb.dto.HotwordDto;
import org.sn.platform.system.kb.dto.HotwordRecordRequest;
import org.sn.platform.system.kb.dto.HotwordRecordResponse;
import org.sn.platform.system.kb.dto.PreviewBlockDto;
import org.sn.platform.system.kb.dto.PublishTaskDto;
import org.sn.platform.system.kb.dto.RetrievalStrategyDto;
import org.sn.platform.system.kb.dto.SaveRetrievalStrategyRequest;
import org.sn.platform.system.kb.dto.UpdateDirectoryRequest;
import org.sn.platform.system.kb.service.KnowledgeAdminService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Service;

@Service
public class InMemoryKnowledgeAdminService implements KnowledgeAdminService {

    private final CopyOnWriteArrayList<DirectoryDto> directories = new CopyOnWriteArrayList<>(
            List.of(
                    new DirectoryDto("dir-001", "制度手册", 12, "企业制度、员工手册、审批规范和组织管理文件。"),
                    new DirectoryDto("dir-002", "报账流程", 8, "差旅报销、日常费用报销、票据规范和财务审批说明。"),
                    new DirectoryDto("dir-003", "常见问题", 24, "覆盖日常咨询场景，用于高频问题沉淀与快速召回。")
            )
    );

    private final List<HotwordDto> hotwords = List.of(
            new HotwordDto("报账", 95),
            new HotwordDto("审批", 87),
            new HotwordDto("发票", 79),
            new HotwordDto("制度", 68),
            new HotwordDto("差旅", 62)
    );

    private final CopyOnWriteArrayList<RetrievalStrategyDto> strategies = new CopyOnWriteArrayList<>(
            List.of(
                    new RetrievalStrategyDto(
                            "GLOBAL_HYBRID",
                            "混合检索",
                            "全局默认",
                            "GLOBAL",
                            "global",
                            8,
                            30,
                            8,
                            0.62,
                            true,
                            true,
                            true,
                            true,
                            "稠密召回 + 关键词召回组合，用于制度和 FAQ 混合场景。",
                            List.of("Dense", "Sparse", "Rerank")
                    ),
                    new RetrievalStrategyDto(
                            "FAQ_PRECISE",
                            "精准问答",
                            "目录：常见问题",
                            "DIRECTORY",
                            "dir-003",
                            5,
                            15,
                            5,
                            0.76,
                            false,
                            false,
                            true,
                            false,
                            "面向高频标准问法，强调相似度阈值和召回速度。",
                            List.of("Threshold", "TopK", "FAQ")
                    ),
                    new RetrievalStrategyDto(
                            "EXPENSE_LONG_DOC",
                            "长文档增强",
                            "目录：报账流程",
                            "DIRECTORY",
                            "dir-002",
                            8,
                            40,
                            10,
                            0.58,
                            true,
                            true,
                            true,
                            true,
                            "更适合制度长文档，结合父子分片和上下文压缩。",
                            List.of("ParentChild", "Compress", "LongDoc")
                    )
            )
    );
    private final CopyOnWriteArrayList<PublishTaskDto> publishTasks = new CopyOnWriteArrayList<>(
            List.of(
                    new PublishTaskDto("task-001", "doc-1001", "制度手册", "v1.0.2", "向量化完成"),
                    new PublishTaskDto("task-002", "doc-1002", "报账流程", "v1.1.0", "等待重排索引"),
                    new PublishTaskDto("task-003", "doc-1003", "常见问题", "v0.9.8", "处理中")
            )
    );

    private final Map<ChunkRuleType, List<PreviewBlockDto>> chunkPreviews = new EnumMap<>(ChunkRuleType.class);
    private final CopyOnWriteArrayList<String> savedDocuments = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<String> hotwordRecords = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<String> seedKeywords = new CopyOnWriteArrayList<>(
            List.of("报账", "审批", "发票", "制度", "差旅", "流程", "知识库", "人工")
    );

    public InMemoryKnowledgeAdminService() {
        chunkPreviews.put(ChunkRuleType.TOKEN, List.of(
                new PreviewBlockDto("分片 1", "固定 Token 分片适合快速接入，能稳定控制每片长度与重叠区间。"),
                new PreviewBlockDto("分片 2", "该策略对 PDF 和长文档解析后的纯文本较友好，适合作为 MVP 默认值。"),
                new PreviewBlockDto("分片 3", "后续可结合重排模型和元数据过滤提升召回稳定性。")
        ));
        chunkPreviews.put(ChunkRuleType.SENTENCE, List.of(
                new PreviewBlockDto("分片 1", "句子分片会优先保持语义边界，更适合 FAQ 和说明性文本。"),
                new PreviewBlockDto("分片 2", "当文本由短句组成时，句子切分能减少语义截断。"),
                new PreviewBlockDto("分片 3", "对复杂长段落的上下文保持略弱，通常建议配合父块补充。")
        ));
        chunkPreviews.put(ChunkRuleType.PARAGRAPH, List.of(
                new PreviewBlockDto("分片 1", "段落分片强调自然结构，适合规章制度、报告和说明文档。"),
                new PreviewBlockDto("分片 2", "它保留了相对完整的叙事上下文，适合生成摘要和溯源引用。"),
                new PreviewBlockDto("分片 3", "缺点是长度分布可能不均，需配合上限控制。")
        ));
        chunkPreviews.put(ChunkRuleType.RECURSIVE, List.of(
                new PreviewBlockDto("分片 1", "递归分片会按标题、段落、句号等层次逐步切分，兼顾完整性与长度约束。"),
                new PreviewBlockDto("分片 2", "适合结构复杂的技术文档和混排文本。"),
                new PreviewBlockDto("分片 3", "它通常是比固定长度更稳妥的升级策略。")
        ));
        chunkPreviews.put(ChunkRuleType.HEADING, List.of(
                new PreviewBlockDto("分片 1", "标题分片按章节层级组织文本，适合制度手册、流程说明、规范文档。"),
                new PreviewBlockDto("分片 2", "每个分片保留标题语境，便于回答时展示来源。"),
                new PreviewBlockDto("分片 3", "若原文标题不规范，需先做结构清洗。")
        ));
        chunkPreviews.put(ChunkRuleType.PARENT_CHILD, List.of(
                new PreviewBlockDto("分片 1", "父子分片会让检索命中子块，但返回时携带父块上下文。"),
                new PreviewBlockDto("分片 2", "这个策略更适合报账流程、审批制度这类需要前后文理解的文档。"),
                new PreviewBlockDto("分片 3", "它是当前方案中最适合长文档问答增强的一种设计。")
        ));
    }

    @Override
    public List<DirectoryDto> listDirectories() {
        return List.copyOf(directories);
    }

    @Override
    public DirectoryDto createDirectory(CreateDirectoryRequest request) {
        DirectoryDto directory = new DirectoryDto(
                "dir-" + UUID.randomUUID().toString().substring(0, 8),
                request.name(),
                0,
                request.description() == null || request.description().isBlank() ? "待补充目录说明" : request.description()
        );
        directories.add(directory);
        return directory;
    }

    @Override
    public DirectoryDto updateDirectory(String directoryId, UpdateDirectoryRequest request) {
        for (int i = 0; i < directories.size(); i++) {
            DirectoryDto directory = directories.get(i);
            if (directory.id().equals(directoryId)) {
                DirectoryDto updated = new DirectoryDto(
                        directory.id(),
                        request.name(),
                        directory.documentCount(),
                        request.description() == null || request.description().isBlank()
                                ? directory.description()
                                : request.description()
                );
                directories.set(i, updated);
                return updated;
            }
        }
        throw new IllegalArgumentException("Directory not found: " + directoryId);
    }

    @Override
    public void deleteDirectory(String directoryId) {
        directories.removeIf(directory -> directory.id().equals(directoryId));
    }

    @Override
    public List<HotwordDto> listHotwords() {
        Map<String, Integer> dynamicScores = new HashMap<>();
        for (HotwordDto hotword : hotwords) {
            dynamicScores.put(hotword.keyword(), hotword.score());
        }
        for (String keyword : hotwordRecords) {
            dynamicScores.merge(keyword, 1, Integer::sum);
        }
        return dynamicScores.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .map(entry -> new HotwordDto(entry.getKey(), entry.getValue()))
                .toList();
    }

    @Override
    public HotwordRecordResponse recordHotword(HotwordRecordRequest request) {
        List<String> extracted = extractKeywords(request.question());
        extracted.forEach(hotwordRecords::add);
        return new HotwordRecordResponse(request.question(), extracted);
    }

    @Override
    public List<RetrievalStrategyDto> listRetrievalStrategies() {
        return List.copyOf(strategies);
    }

    @Override
    public RetrievalStrategyDto createRetrievalStrategy(SaveRetrievalStrategyRequest request) {
        boolean duplicate = strategies.stream()
                .anyMatch(item -> item.strategyCode().equalsIgnoreCase(request.strategyCode()));
        if (duplicate) {
            throw new IllegalArgumentException("Strategy already exists: " + request.strategyCode());
        }
        RetrievalStrategyDto strategy = toStrategyDto(request);
        strategies.add(strategy);
        return strategy;
    }

    @Override
    public RetrievalStrategyDto updateRetrievalStrategy(String strategyCode, SaveRetrievalStrategyRequest request) {
        for (int i = 0; i < strategies.size(); i++) {
            RetrievalStrategyDto strategy = strategies.get(i);
            if (strategy.strategyCode().equals(strategyCode)) {
                RetrievalStrategyDto updated = toStrategyDto(
                        new SaveRetrievalStrategyRequest(
                                strategyCode,
                                request.name(),
                                request.scopeType(),
                                request.scopeId(),
                                request.recallTopK(),
                                request.candidateTopK(),
                                request.rerankTopN(),
                                request.similarityThreshold(),
                                request.enableQueryRewrite(),
                                request.enableMultiQuery(),
                                request.enableRerank(),
                                request.enableCompress(),
                                request.description(),
                                request.tags()
                        )
                );
                strategies.set(i, updated);
                return updated;
            }
        }
        throw new IllegalArgumentException("Strategy not found: " + strategyCode);
    }

    @Override
    public void deleteRetrievalStrategy(String strategyCode) {
        boolean removed = strategies.removeIf(item -> item.strategyCode().equals(strategyCode));
        if (!removed) {
            throw new IllegalArgumentException("Strategy not found: " + strategyCode);
        }
    }

    @Override
    public List<PublishTaskDto> listPublishTasks() {
        return List.copyOf(publishTasks);
    }

    @Override
    public DocumentUploadResponse buildUploadPreview(DocumentUploadRequest request) {
        return new DocumentUploadResponse(
                "doc-" + UUID.randomUUID().toString().substring(0, 8),
                request.directoryId(),
                request.fileName(),
                List.of(
                        new PreviewBlockDto("分段 1", "本文档介绍公司制度总览，涵盖组织架构、职责边界和例外审批流程。"),
                        new PreviewBlockDto("分段 2", "本段聚焦考勤管理和请假流程，包含打卡异常和补签说明。"),
                        new PreviewBlockDto("分段 3", "本段聚焦报账流程，强调票据校验、附件要求和审批链路。")
                )
        );
    }

    @Override
    public ChunkPreviewResponse buildChunkPreview(ChunkPreviewRequest request) {
        Map<String, Integer> config = request.config() == null ? Map.of() : request.config();
        List<PreviewBlockDto> baseBlocks = chunkPreviews.getOrDefault(request.ruleType(), chunkPreviews.get(ChunkRuleType.TOKEN));
        List<PreviewBlockDto> previews = new ArrayList<>(baseBlocks.size());
        for (PreviewBlockDto block : baseBlocks) {
            previews.add(new PreviewBlockDto(block.title(), appendConfigSuffix(block.content(), config)));
        }
        return new ChunkPreviewResponse(request.documentId(), request.ruleType(), config, previews);
    }

    @Override
    public DocumentSaveResponse saveDocument(DocumentSaveRequest request) {
        savedDocuments.add(request.documentId());
        return new DocumentSaveResponse(
                request.documentId(),
                "SAVED",
                "文档元数据已暂存，当前分片规则和预览结果可继续用于后续发布。"
        );
    }

    @Override
    public DocumentPublishResponse publishDocument(DocumentPublishRequest request) {
        publishTasks.add(0, new PublishTaskDto(
                "task-" + UUID.randomUUID().toString().substring(0, 8),
                request.documentId(),
                findDirectoryName(request.directoryId()),
                "v1.0." + (publishTasks.size() + 1),
                "PROCESSING"
        ));
        return new DocumentPublishResponse(
                request.documentId(),
                "publish-" + UUID.randomUUID().toString().substring(0, 8),
                "PROCESSING",
                "知识已进入发布队列，后续将异步执行向量化入库。"
        );
    }

    private String findDirectoryName(String directoryId) {
        return directories.stream()
                .filter(item -> item.id().equals(directoryId))
                .map(DirectoryDto::name)
                .findFirst()
                .orElse("未命名文档");
    }

    private String appendConfigSuffix(String content, Map<String, Integer> config) {
        if (config.isEmpty()) {
            return content;
        }
        StringBuilder builder = new StringBuilder(content).append(" 当前参数：");
        config.forEach((key, value) -> builder.append(key).append("=").append(value).append(" "));
        return builder.toString().trim();
    }

    private RetrievalStrategyDto toStrategyDto(SaveRetrievalStrategyRequest request) {
        String scopeType = normalizeScopeType(request.scopeType());
        return new RetrievalStrategyDto(
                request.strategyCode(),
                request.name(),
                buildScopeLabel(scopeType, request.scopeId()),
                scopeType,
                request.scopeId(),
                request.recallTopK(),
                request.candidateTopK(),
                request.rerankTopN(),
                request.similarityThreshold(),
                request.enableQueryRewrite(),
                request.enableMultiQuery(),
                request.enableRerank(),
                request.enableCompress(),
                request.description() == null || request.description().isBlank() ? "待补充策略说明" : request.description(),
                request.tags() == null ? List.of() : request.tags().stream().filter(Objects::nonNull).toList()
        );
    }

    private String normalizeScopeType(String scopeType) {
        String value = scopeType == null ? "" : scopeType.trim().toUpperCase();
        return switch (value) {
            case "GLOBAL", "KNOWLEDGE_BASE", "DIRECTORY" -> value;
            default -> throw new IllegalArgumentException("Unsupported scopeType: " + scopeType);
        };
    }

    private String buildScopeLabel(String scopeType, String scopeId) {
        if ("GLOBAL".equals(scopeType)) {
            return "全局默认";
        }
        if ("KNOWLEDGE_BASE".equals(scopeType)) {
            return scopeId == null || scopeId.isBlank() ? "知识库：未绑定" : "知识库：" + scopeId;
        }
        if (scopeId == null || scopeId.isBlank()) {
            return "目录：未绑定";
        }
        return directories.stream()
                .filter(item -> item.id().equals(scopeId))
                .map(item -> "目录：" + item.name())
                .findFirst()
                .orElse("目录：" + scopeId);
    }

    private List<String> extractKeywords(String question) {
        String normalizedQuestion = question == null ? "" : question.trim();
        if (normalizedQuestion.isBlank()) {
            return List.of();
        }
        List<String> extracted = new ArrayList<>();
        for (String keyword : seedKeywords) {
            if (normalizedQuestion.contains(keyword)) {
                extracted.add(keyword);
            }
        }
        if (extracted.isEmpty()) {
            String[] fallbackTokens = normalizedQuestion.replaceAll("[^\\p{IsHan}A-Za-z0-9 ]", " ")
                    .trim()
                    .split("\\s+");
            for (String token : fallbackTokens) {
                if (token.length() >= 2 && token.length() <= 12) {
                    extracted.add(token);
                }
                if (extracted.size() >= 3) {
                    break;
                }
            }
        }
        extracted.forEach(seedKeywords::addIfAbsent);
        return extracted.stream().distinct().toList();
    }
}
