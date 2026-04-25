package org.sn.platform.system.kb.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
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
import org.sn.platform.system.kb.persistence.HotwordDailyStatEntity;
import org.sn.platform.system.kb.persistence.HotwordDailyStatRepository;
import org.sn.platform.system.kb.persistence.HotwordRecordEntity;
import org.sn.platform.system.kb.persistence.HotwordRecordRepository;
import org.sn.platform.system.kb.persistence.KbDirectoryEntity;
import org.sn.platform.system.kb.persistence.KbDirectoryRepository;
import org.sn.platform.system.kb.persistence.KbDocumentEntity;
import org.sn.platform.system.kb.persistence.KbDocumentRepository;
import org.sn.platform.system.kb.persistence.KbPublishTaskEntity;
import org.sn.platform.system.kb.persistence.KbPublishTaskRepository;
import org.sn.platform.system.kb.persistence.KbRetrievalStrategyEntity;
import org.sn.platform.system.kb.persistence.KbRetrievalStrategyRepository;
import org.sn.platform.system.kb.service.KnowledgeAdminService;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Primary
public class JpaKnowledgeAdminService implements KnowledgeAdminService {

    private final KbDirectoryRepository directoryRepo;
    private final KbDocumentRepository documentRepo;
    private final KbRetrievalStrategyRepository strategyRepo;
    private final KbPublishTaskRepository publishTaskRepo;
    private final HotwordRecordRepository hotwordRecordRepo;
    private final HotwordDailyStatRepository hotwordDailyStatRepo;
    private final ObjectMapper objectMapper;

    // 简单“关键词种子”，用于 MVP 热词抽取；会在 record 时动态扩展。
    private final List<String> seedKeywords = new ArrayList<>(List.of("报账", "报销", "审批", "发票", "制度", "差旅", "费用", "补贴", "卡住", "紧急"));

    public JpaKnowledgeAdminService(
            KbDirectoryRepository directoryRepo,
            KbDocumentRepository documentRepo,
            KbRetrievalStrategyRepository strategyRepo,
            KbPublishTaskRepository publishTaskRepo,
            HotwordRecordRepository hotwordRecordRepo,
            HotwordDailyStatRepository hotwordDailyStatRepo,
            ObjectMapper objectMapper
    ) {
        this.directoryRepo = directoryRepo;
        this.documentRepo = documentRepo;
        this.strategyRepo = strategyRepo;
        this.publishTaskRepo = publishTaskRepo;
        this.hotwordRecordRepo = hotwordRecordRepo;
        this.hotwordDailyStatRepo = hotwordDailyStatRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<DirectoryDto> listDirectories() {
        return directoryRepo.findAll().stream()
                .sorted(Comparator.comparing(KbDirectoryEntity::getName))
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional
    public DirectoryDto createDirectory(CreateDirectoryRequest request) {
        KbDirectoryEntity e = new KbDirectoryEntity();
        e.setId("dir-" + UUID.randomUUID().toString().substring(0, 8));
        e.setName(request.name());
        e.setDocCount(0);
        e.setDescription(request.description());
        e.setCreatedAt(Instant.now());
        e.setUpdatedAt(Instant.now());
        return toDto(directoryRepo.save(e));
    }

    @Override
    @Transactional
    public DirectoryDto updateDirectory(String directoryId, UpdateDirectoryRequest request) {
        KbDirectoryEntity e = directoryRepo.findById(directoryId)
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));
        e.setName(request.name());
        e.setDescription(request.description());
        e.setUpdatedAt(Instant.now());
        return toDto(directoryRepo.save(e));
    }

    @Override
    @Transactional
    public void deleteDirectory(String directoryId) {
        directoryRepo.deleteById(directoryId);
    }

    @Override
    public List<HotwordDto> listHotwords() {
        LocalDate today = LocalDate.now();
        return hotwordDailyStatRepo.findTop20ByStatDateOrderByCntDesc(today).stream()
                .map(s -> new HotwordDto(s.getKeyword(), s.getCnt()))
                .toList();
    }

    @Override
    @Transactional
    public HotwordRecordResponse recordHotword(HotwordRecordRequest request) {
        String question = request.question();
        List<String> keywords = extractKeywords(question);

        LocalDate today = LocalDate.now();
        for (String k : keywords) {
            HotwordRecordEntity rec = new HotwordRecordEntity();
            rec.setRecordDate(today);
            rec.setQuestion(question);
            rec.setKeyword(k);
            rec.setKnowledgeBaseId(request.directoryId());
            rec.setCreatedAt(Instant.now());
            hotwordRecordRepo.save(rec);

            HotwordDailyStatEntity stat = hotwordDailyStatRepo.findByStatDateAndKeyword(today, k)
                    .orElseGet(() -> {
                        HotwordDailyStatEntity s = new HotwordDailyStatEntity();
                        s.setStatDate(today);
                        s.setKeyword(k);
                        s.setCnt(0);
                        s.setUpdatedAt(Instant.now());
                        return s;
                    });
            stat.setCnt(stat.getCnt() + 1);
            stat.setUpdatedAt(Instant.now());
            hotwordDailyStatRepo.save(stat);
        }
        return new HotwordRecordResponse(question, keywords);
    }

    @Override
    public List<RetrievalStrategyDto> listRetrievalStrategies() {
        return strategyRepo.findAll().stream()
                .sorted(Comparator.comparing(KbRetrievalStrategyEntity::getStrategyCode))
                .map(this::toDto)
                .toList();
    }

    @Override
    @Transactional
    public RetrievalStrategyDto createRetrievalStrategy(SaveRetrievalStrategyRequest request) {
        String code = request.strategyCode();
        if (strategyRepo.existsById(code)) {
            throw new IllegalArgumentException("strategyCode already exists: " + code);
        }
        KbRetrievalStrategyEntity e = toEntity(request);
        e.setCreatedAt(Instant.now());
        e.setUpdatedAt(Instant.now());
        return toDto(strategyRepo.save(e));
    }

    @Override
    @Transactional
    public RetrievalStrategyDto updateRetrievalStrategy(String strategyCode, SaveRetrievalStrategyRequest request) {
        KbRetrievalStrategyEntity e = strategyRepo.findById(strategyCode)
                .orElseThrow(() -> new IllegalArgumentException("strategy not found: " + strategyCode));
        KbRetrievalStrategyEntity updated = toEntity(request);
        updated.setStrategyCode(strategyCode);
        updated.setCreatedAt(e.getCreatedAt());
        updated.setUpdatedAt(Instant.now());
        return toDto(strategyRepo.save(updated));
    }

    @Override
    @Transactional
    public void deleteRetrievalStrategy(String strategyCode) {
        strategyRepo.deleteById(strategyCode);
    }

    @Override
    public List<PublishTaskDto> listPublishTasks() {
        return publishTaskRepo.findTop50ByOrderByCreatedAtDesc().stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public DocumentUploadResponse buildUploadPreview(DocumentUploadRequest request) {
        // MVP：上传预览仅做“模拟分段”，不依赖持久化。
        String docId = "doc-" + UUID.randomUUID().toString().substring(0, 8);
        List<PreviewBlockDto> segments = List.of(
                new PreviewBlockDto("段落 1", "（MVP）这里是解析后的文本片段预览，文件：" + request.fileName()),
                new PreviewBlockDto("段落 2", "后续可替换为真实解析器（PDF/DOCX/XLSX/MD）。"),
                new PreviewBlockDto("段落 3", "当前仅用于前后端联调与规则预览。")
        );
        return new DocumentUploadResponse(docId, request.directoryId(), request.fileName(), segments);
    }

    @Override
    public ChunkPreviewResponse buildChunkPreview(ChunkPreviewRequest request) {
        // MVP：分片规则预览仅做占位，保证接口可用（真实 chunk 生成在发布时异步执行）。
        Map<String, Integer> config = request.config() == null ? Map.of() : request.config();
        List<PreviewBlockDto> previews = List.of(
                new PreviewBlockDto("chunk-1", "（MVP）chunk 预览：ruleType=" + request.ruleType() + ", docId=" + request.documentId()),
                new PreviewBlockDto("chunk-2", "当前参数：" + config),
                new PreviewBlockDto("chunk-3", "后续在发布任务中生成并写入 kb_chunk / 向量库。")
        );
        return new ChunkPreviewResponse(request.documentId(), request.ruleType(), config, previews);
    }

    @Override
    @Transactional
    public DocumentSaveResponse saveDocument(DocumentSaveRequest request) {
        KbDocumentEntity doc = documentRepo.findById(request.documentId()).orElseGet(() -> {
            KbDocumentEntity e = new KbDocumentEntity();
            e.setId(request.documentId());
            e.setCreatedAt(Instant.now());
            return e;
        });
        doc.setDirectoryId(request.directoryId());
        doc.setSourceName(request.fileName());
        doc.setStatus("SAVED");
        doc.setUpdatedAt(Instant.now());
        documentRepo.save(doc);

        // 同步更新目录 doc_count（MVP：用简单计数，不做复杂一致性）
        directoryRepo.findById(request.directoryId()).ifPresent(dir -> {
            dir.setDocCount(Math.max(0, dir.getDocCount() + 1));
            dir.setUpdatedAt(Instant.now());
            directoryRepo.save(dir);
        });

        return new DocumentSaveResponse(
                request.documentId(),
                "SAVED",
                "文档元数据已保存到数据库，当前分片规则与预览可用于后续发布。"
        );
    }

    @Override
    @Transactional
    public DocumentPublishResponse publishDocument(DocumentPublishRequest request) {
        // 标记文档状态
        KbDocumentEntity doc = documentRepo.findById(request.documentId())
                .orElseThrow(() -> new IllegalArgumentException("document not found: " + request.documentId()));
        doc.setStatus("PUBLISHING");
        doc.setUpdatedAt(Instant.now());
        documentRepo.save(doc);

        String publishId = "publish-" + UUID.randomUUID().toString().substring(0, 8);
        String version = "v1.0." + (publishTaskRepo.count() + 1);

        KbPublishTaskEntity task = new KbPublishTaskEntity();
        task.setTaskId("task-" + UUID.randomUUID().toString().substring(0, 8));
        task.setDocumentId(request.documentId());
        task.setDirectoryId(request.directoryId());
        task.setDirectoryName(findDirectoryName(request.directoryId()));
        task.setPublishVersion(version);
        task.setStatus("PROCESSING");
        task.setCreatedAt(Instant.now());
        publishTaskRepo.save(task);

        return new DocumentPublishResponse(
                request.documentId(),
                publishId,
                "PROCESSING",
                "知识已进入发布队列（已落库），后续将异步执行向量化入库。"
        );
    }

    private DirectoryDto toDto(KbDirectoryEntity e) {
        return new DirectoryDto(e.getId(), e.getName(), e.getDocCount(), e.getDescription());
    }

    private PublishTaskDto toDto(KbPublishTaskEntity e) {
        return new PublishTaskDto(e.getTaskId(), e.getDocumentId(), e.getDirectoryName(), e.getPublishVersion(), e.getStatus());
    }

    private RetrievalStrategyDto toDto(KbRetrievalStrategyEntity e) {
        List<String> tags = parseTags(e.getTagsJson());
        return new RetrievalStrategyDto(
                e.getStrategyCode(),
                e.getName(),
                e.getScopeLabel(),
                e.getScopeType(),
                e.getScopeId(),
                nvl(e.getRecallTopK()),
                nvl(e.getCandidateTopK()),
                nvl(e.getRerankTopN()),
                e.getSimilarityThreshold() == null ? 0.0 : e.getSimilarityThreshold(),
                bool(e.getEnableQueryRewrite()),
                bool(e.getEnableMultiQuery()),
                bool(e.getEnableRerank()),
                bool(e.getEnableCompress()),
                e.getDescription(),
                tags
        );
    }

    private KbRetrievalStrategyEntity toEntity(SaveRetrievalStrategyRequest request) {
        String scopeType = normalizeScopeType(request.scopeType());
        KbRetrievalStrategyEntity e = new KbRetrievalStrategyEntity();
        e.setStrategyCode(request.strategyCode());
        e.setName(request.name());
        e.setScopeLabel(buildScopeLabel(scopeType, request.scopeId()));
        e.setScopeType(scopeType);
        e.setScopeId(request.scopeId());
        e.setRecallTopK(request.recallTopK());
        e.setCandidateTopK(request.candidateTopK());
        e.setRerankTopN(request.rerankTopN());
        e.setSimilarityThreshold(request.similarityThreshold());
        e.setEnableQueryRewrite(request.enableQueryRewrite());
        e.setEnableMultiQuery(request.enableMultiQuery());
        e.setEnableRerank(request.enableRerank());
        e.setEnableCompress(request.enableCompress());
        e.setDescription(request.description() == null || request.description().isBlank() ? "待补充策略说明" : request.description());
        e.setTagsJson(writeTags(request.tags()));
        return e;
    }

    private String findDirectoryName(String directoryId) {
        return directoryRepo.findById(directoryId).map(KbDirectoryEntity::getName).orElse(directoryId);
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
        return directoryRepo.findById(scopeId).map(item -> "目录：" + item.getName()).orElse("目录：" + scopeId);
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
        // 动态扩展种子（MVP 级别，纯内存）
        extracted.stream().distinct().forEach(k -> {
            if (!seedKeywords.contains(k)) {
                seedKeywords.add(k);
            }
        });
        return extracted.stream().distinct().toList();
    }

    private List<String> parseTags(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, objectMapper.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private String writeTags(List<String> tags) {
        if (tags == null) {
            return "[]";
        }
        List<String> cleaned = tags.stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isBlank()).toList();
        try {
            return objectMapper.writeValueAsString(cleaned);
        } catch (Exception ignored) {
            return "[]";
        }
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    private static boolean bool(Boolean v) {
        return v != null && v;
    }
}
