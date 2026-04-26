package org.sn.platform.system.kb.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.sn.platform.common.mq.KbIndexChunkMessage;
import org.sn.platform.common.mq.KbPublishIndexMessage;
import org.sn.platform.common.mq.KbPublishMqConstants;
import org.sn.platform.system.kb.dto.ChunkPreviewRequest;
import org.sn.platform.system.kb.dto.ChunkPreviewResponse;
import org.sn.platform.system.kb.dto.ChunkRuleType;
import org.sn.platform.system.kb.dto.CreateDirectoryRequest;
import org.sn.platform.system.kb.dto.DirectoryDto;
import org.sn.platform.system.kb.dto.DocumentPublishRequest;
import org.sn.platform.system.kb.dto.DocumentPublishResponse;
import org.sn.platform.system.kb.dto.DocumentSaveRequest;
import org.sn.platform.system.kb.dto.DocumentSaveResponse;
import org.sn.platform.system.kb.dto.DocumentDto;
import org.sn.platform.system.kb.dto.DocumentSegmentDto;
import org.sn.platform.system.kb.dto.DocumentUploadRequest;
import org.sn.platform.system.kb.dto.DocumentUploadResponse;
import org.sn.platform.system.kb.dto.HotwordDto;
import org.sn.platform.system.kb.dto.HotwordRecordRequest;
import org.sn.platform.system.kb.dto.HotwordRecordResponse;
import org.sn.platform.system.kb.dto.LatestSavedDocumentDto;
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
import org.sn.platform.system.kb.persistence.KbChunkEntity;
import org.sn.platform.system.kb.persistence.KbChunkRepository;
import org.sn.platform.system.kb.persistence.KbChunkRuleEntity;
import org.sn.platform.system.kb.persistence.KbChunkRuleRepository;
import org.sn.platform.system.kb.persistence.KbDocumentFileEntity;
import org.sn.platform.system.kb.persistence.KbDocumentFileRepository;
import org.sn.platform.system.kb.persistence.KbDocumentEntity;
import org.sn.platform.system.kb.persistence.KbDocumentRepository;
import org.sn.platform.system.kb.persistence.KbDocumentSegmentEntity;
import org.sn.platform.system.kb.persistence.KbDocumentSegmentRepository;
import org.sn.platform.system.kb.persistence.KbPublishTaskEntity;
import org.sn.platform.system.kb.persistence.KbPublishTaskRepository;
import org.sn.platform.system.kb.persistence.KbRetrievalStrategyEntity;
import org.sn.platform.system.kb.persistence.KbRetrievalStrategyRepository;
import org.sn.platform.system.kb.service.KnowledgeAdminService;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.xml.sax.SAXException;

@Service
@Primary
public class JpaKnowledgeAdminService implements KnowledgeAdminService {

    private final KbDirectoryRepository directoryRepo;
    private final KbDocumentRepository documentRepo;
    private final KbDocumentFileRepository documentFileRepo;
    private final KbDocumentSegmentRepository segmentRepo;
    private final KbChunkRepository chunkRepo;
    private final KbChunkRuleRepository chunkRuleRepo;
    private final KbRetrievalStrategyRepository strategyRepo;
    private final KbPublishTaskRepository publishTaskRepo;
    private final HotwordRecordRepository hotwordRecordRepo;
    private final HotwordDailyStatRepository hotwordDailyStatRepo;
    private final ObjectMapper objectMapper;
    private final RabbitTemplate rabbitTemplate;

    public JpaKnowledgeAdminService(
            KbDirectoryRepository directoryRepo,
            KbDocumentRepository documentRepo,
            KbDocumentFileRepository documentFileRepo,
            KbDocumentSegmentRepository segmentRepo,
            KbChunkRepository chunkRepo,
            KbChunkRuleRepository chunkRuleRepo,
            KbRetrievalStrategyRepository strategyRepo,
            KbPublishTaskRepository publishTaskRepo,
            HotwordRecordRepository hotwordRecordRepo,
            HotwordDailyStatRepository hotwordDailyStatRepo,
            ObjectMapper objectMapper,
            RabbitTemplate rabbitTemplate
    ) {
        this.directoryRepo = directoryRepo;
        this.documentRepo = documentRepo;
        this.documentFileRepo = documentFileRepo;
        this.segmentRepo = segmentRepo;
        this.chunkRepo = chunkRepo;
        this.chunkRuleRepo = chunkRuleRepo;
        this.strategyRepo = strategyRepo;
        this.publishTaskRepo = publishTaskRepo;
        this.hotwordRecordRepo = hotwordRecordRepo;
        this.hotwordDailyStatRepo = hotwordDailyStatRepo;
        this.objectMapper = objectMapper;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public List<DirectoryDto> listDirectories() {
        return directoryRepo.findAllByDeletedFalse().stream()
                .sorted(Comparator.comparing(KbDirectoryEntity::getName))
                .map(this::toDto)
                .toList();
    }

    @Override
    public DirectoryDto getDirectory(String directoryId) {
        return directoryRepo.findByIdAndDeletedFalse(directoryId)
                .map(this::toDto)
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));
    }

    @Override
    @Transactional
    public DirectoryDto createDirectory(CreateDirectoryRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isBlank()) {
            throw new IllegalStateException("Directory name is required");
        }
        if (directoryRepo.existsByNameIgnoreCaseAndDeletedFalse(name)) {
            throw new IllegalStateException("Directory name already exists: " + name);
        }
        KbDirectoryEntity e = new KbDirectoryEntity();
        e.setId("dir-" + UUID.randomUUID().toString().substring(0, 8));
        e.setName(name);
        e.setDocCount(0);
        e.setDescription(request.description());
        e.setCreatedAt(Instant.now());
        e.setUpdatedAt(Instant.now());
        e.setDeleted(false);
        return toDto(directoryRepo.save(e));
    }

    @Override
    @Transactional
    public DirectoryDto updateDirectory(String directoryId, UpdateDirectoryRequest request) {
        KbDirectoryEntity e = directoryRepo.findByIdAndDeletedFalse(directoryId)
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isBlank()) {
            throw new IllegalStateException("Directory name is required");
        }
        if (!e.getName().equalsIgnoreCase(name) && directoryRepo.existsByNameIgnoreCaseAndDeletedFalse(name)) {
            throw new IllegalStateException("Directory name already exists: " + name);
        }
        e.setName(name);
        e.setDescription(request.description());
        e.setUpdatedAt(Instant.now());
        return toDto(directoryRepo.save(e));
    }

    @Override
    @Transactional
    public void deleteDirectory(String directoryId) {
        KbDirectoryEntity e = directoryRepo.findByIdAndDeletedFalse(directoryId)
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));
        if (documentRepo.existsByDirectoryId(directoryId)) {
            throw new IllegalStateException("Directory has documents, cannot delete: " + directoryId);
        }
        e.setDeleted(true);
        e.setUpdatedAt(Instant.now());
        directoryRepo.save(e);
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
        // Deprecated endpoint: keep it for backward compatibility, but do not return hard-coded preview data.
        // The real flow is `/documents/upload` (multipart) which persists the file and returns preview blocks.
        throw new IllegalStateException("upload-preview is deprecated, please use /api/kb/documents/upload");
    }

    @Override
    @Transactional
    public DocumentUploadResponse uploadDocument(String directoryId, MultipartFile file) {
        if (directoryId == null || directoryId.isBlank()) {
            throw new IllegalStateException("directoryId is required");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalStateException("file is required");
        }
        directoryRepo.findByIdAndDeletedFalse(directoryId)
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));

        String originalName = file.getOriginalFilename();
        String fileName = (originalName == null || originalName.isBlank()) ? "upload.bin" : originalName.trim();

        byte[] content;
        try {
            content = file.getBytes();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read uploaded file");
        }

        String sha256 = sha256Hex(content);
        if (sha256 != null && !sha256.isBlank()) {
            long cnt = documentFileRepo.countByDirectoryIdAndSha256(directoryId.trim(), sha256);
            if (cnt > 0) {
                throw new IllegalStateException("Duplicate file already exists in this knowledge base: " + fileName);
            }
        }

        // IMPORTANT: do not persist anything at preview stage.
        List<String> segmentBlocks = buildSegmentBlocks(fileName, file.getContentType(), content);
        return new DocumentUploadResponse(null, directoryId.trim(), fileName, toPreviewBlocksAll(segmentBlocks));
    }

    @Override
    @Transactional
    public DocumentUploadResponse commitUploadDocument(String directoryId, MultipartFile file) {
        if (directoryId == null || directoryId.isBlank()) {
            throw new IllegalStateException("directoryId is required");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalStateException("file is required");
        }
        KbDirectoryEntity dir = directoryRepo.findByIdAndDeletedFalse(directoryId.trim())
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));

        String originalName = file.getOriginalFilename();
        String fileName = (originalName == null || originalName.isBlank()) ? "upload.bin" : originalName.trim();
        String docId = "doc-" + UUID.randomUUID().toString().substring(0, 8);

        byte[] content;
        try {
            content = file.getBytes();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read uploaded file");
        }

        String sha256 = sha256Hex(content);
        if (sha256 != null && !sha256.isBlank()) {
            long cnt = documentFileRepo.countByDirectoryIdAndSha256(directoryId.trim(), sha256);
            if (cnt > 0) {
                throw new IllegalStateException("Duplicate file already exists in this knowledge base: " + fileName);
            }
        }

        Instant now = Instant.now();

        // Commit: document is visible in knowledge list after this call.
        KbDocumentEntity doc = new KbDocumentEntity();
        doc.setId(docId);
        doc.setDirectoryId(directoryId.trim());
        doc.setSourceName(fileName);
        doc.setStatus("SAVED");
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        documentRepo.save(doc);

        KbDocumentFileEntity f = new KbDocumentFileEntity();
        f.setDocumentId(docId);
        f.setFileName(fileName);
        f.setContentType(file.getContentType());
        f.setFileSize(content.length);
        f.setSha256(sha256);
        f.setContent(content);
        f.setCreatedAt(now);
        f.setUpdatedAt(now);
        documentFileRepo.save(f);

        // Persist segments at commit time.
        List<String> blocks = buildSegmentBlocks(fileName, file.getContentType(), content);
        persistSegments(docId, blocks);

        // Update doc_count on commit.
        dir.setDocCount(Math.max(0, dir.getDocCount() + 1));
        dir.setUpdatedAt(now);
        directoryRepo.save(dir);

        // Return full segments so UI can display complete preview after save/commit.
        return new DocumentUploadResponse(docId, directoryId.trim(), fileName, toPreviewBlocksAll(blocks));
    }

    @Override
    public LatestSavedDocumentDto getLatestSavedDocument(String directoryId) {
        if (directoryId == null || directoryId.isBlank()) {
            throw new IllegalStateException("directoryId is required");
        }
        directoryRepo.findByIdAndDeletedFalse(directoryId.trim())
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));

        return documentRepo.findTop1ByDirectoryIdAndStatusOrderByUpdatedAtDesc(directoryId.trim(), "SAVED")
                .map(d -> new LatestSavedDocumentDto(directoryId.trim(), d.getId(), d.getSourceName()))
                .orElseThrow(() -> new IllegalArgumentException("No saved document found for directory: " + directoryId));
    }

    @Override
    public List<DocumentSegmentDto> listDocumentSegments(String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        String docId = documentId.trim();
        documentRepo.findById(docId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
        List<KbDocumentSegmentEntity> saved = segmentRepo.findByDocumentIdAndDeletedFalseOrderBySegNoAsc(docId);
        if (saved != null && !saved.isEmpty()) {
            return saved.stream()
                    .map(s -> new DocumentSegmentDto(s.getSegNo(), "分段 " + s.getSegNo(), s.getContent()))
                    .toList();
        }

        // If the user hasn't saved chunk config yet, segments may not be persisted.
        // Return computed preview segments (without persisting) so UI can still preview full text.
        KbDocumentFileEntity file = documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(docId)
                .orElseThrow(() -> new IllegalArgumentException("document file not found: " + docId));
        List<String> blocks = buildSegmentBlocks(file.getFileName(), file.getContentType(), file.getContent());
        List<DocumentSegmentDto> out = new ArrayList<>();
        int i = 1;
        for (String b : blocks) {
            out.add(new DocumentSegmentDto(i, "分段 " + i, b));
            i++;
        }
        return out;
    }

    @Override
    public List<PreviewBlockDto> listDocumentChunks(String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        String docId = documentId.trim();
        documentRepo.findById(docId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
        List<KbChunkEntity> chunks = chunkRepo.findTop50ByDocumentIdAndDeletedFalseOrderByCreatedAtAsc(docId);
        List<PreviewBlockDto> out = new ArrayList<>();
        int i = 1;
        for (KbChunkEntity c : chunks) {
            out.add(new PreviewBlockDto("分片 " + i, c.getChunkText() == null ? "" : c.getChunkText()));
            i++;
        }
        return out;
    }

    @Override
    public List<DocumentDto> listDocuments(String directoryId) {
        if (directoryId == null || directoryId.isBlank()) {
            throw new IllegalStateException("directoryId is required");
        }
        directoryRepo.findByIdAndDeletedFalse(directoryId.trim())
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + directoryId));
        return documentRepo.findTop100ByDirectoryIdOrderByUpdatedAtDesc(directoryId.trim()).stream()
                .map(this::toDto)
                .toList();
    }

    @Override
    public DocumentDto getDocument(String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        return documentRepo.findById(documentId.trim())
                .map(this::toDto)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
    }

    @Override
    @Transactional
    public void deleteDocument(String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        String docId = documentId.trim();
        documentRepo.findById(docId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));

        // Hard delete: file/blob + segments + chunks + doc row.
        segmentRepo.deleteByDocumentId(docId);
        chunkRepo.deleteByDocumentId(docId);
        chunkRuleRepo.deleteById(docId);
        // document files are stored by auto-increment id; delete all by iterating the latest first is ok for MVP.
        documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(docId).ifPresent(documentFileRepo::delete);
        documentRepo.deleteById(docId);
    }

    @Override
    public ChunkPreviewResponse buildChunkPreview(ChunkPreviewRequest request) {
        if (request == null) {
            throw new IllegalStateException("request is required");
        }
        String documentId = request.documentId() == null ? "" : request.documentId().trim();
        if (documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }

        KbDocumentFileEntity file = documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(documentId)
                .orElseThrow(() -> new IllegalArgumentException("document file not found: " + documentId));

        String text = tryReadText(file.getFileName(), file.getContentType(), file.getContent());
        if (text == null) {
            Map<String, Integer> config = request.config() == null ? Map.of() : request.config();
            List<PreviewBlockDto> previews = List.of(
                    new PreviewBlockDto("chunk-1", "当前文件类型暂不支持分片预览：" + file.getFileName()),
                    new PreviewBlockDto("chunk-2", "contentType=" + (file.getContentType() == null ? "-" : file.getContentType())),
                    new PreviewBlockDto("chunk-3", "你仍然可以保存并发布；后续可扩展 PDF/DOCX 解析器。")
            );
            return new ChunkPreviewResponse(documentId, request.ruleType(), config, previews, previews.size());
        }

        Map<String, Integer> config = request.config() == null ? Map.of() : request.config();
        List<String> chunks = buildChunks(request.ruleType(), config, text);
        List<PreviewBlockDto> previews = new ArrayList<>();
        int limit = Math.min(9, chunks.size());
        for (int i = 0; i < limit; i++) {
            previews.add(new PreviewBlockDto("chunk-" + (i + 1), chunks.get(i)));
        }
        if (chunks.size() > limit) {
            previews.add(new PreviewBlockDto("...", "还有 " + (chunks.size() - limit) + " 个分片未展示（已按规则生成，预览仅截取前 " + limit + " 个）"));
        }
        return new ChunkPreviewResponse(documentId, request.ruleType(), config, previews, chunks.size());
    }

    @Override
    @Transactional
    public DocumentSaveResponse saveDocument(DocumentSaveRequest request) {
        KbDirectoryEntity dir = directoryRepo.findByIdAndDeletedFalse(request.directoryId())
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + request.directoryId()));

        KbDocumentEntity doc = documentRepo.findById(request.documentId()).orElse(null);
        boolean isNew = (doc == null);
        if (isNew) {
            doc = new KbDocumentEntity();
            doc.setId(request.documentId());
            doc.setCreatedAt(Instant.now());
        }
        String previousStatus = doc.getStatus();
        String previousDirectoryId = doc.getDirectoryId();

        doc.setDirectoryId(request.directoryId());
        doc.setSourceName(request.fileName());
        doc.setStatus("SAVED");
        doc.setUpdatedAt(Instant.now());
        documentRepo.save(doc);
        final String docId = doc.getId();

        persistChunkRule(docId, request.ruleType(), request.config());

        // Persist chunks based on the saved rule/config.
        persistChunks(docId, request.directoryId(), request.ruleType(), request.config());

        // Persist segments after save (requirement: do not store segments at upload time).
        documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(docId).ifPresent(file -> {
            List<String> blocks = buildSegmentBlocks(file.getFileName(), file.getContentType(), file.getContent());
            persistSegments(docId, blocks);
        });

        // Update directory doc_count once per doc, for this directory.
        boolean shouldCount = isNew
                || previousDirectoryId == null
                || !previousDirectoryId.equals(request.directoryId())
                || previousStatus == null
                || !"SAVED".equalsIgnoreCase(previousStatus);
        if (shouldCount) {
            dir.setDocCount(Math.max(0, dir.getDocCount() + 1));
            dir.setUpdatedAt(Instant.now());
            directoryRepo.save(dir);
        }

        return new DocumentSaveResponse(
                request.documentId(),
                "SAVED",
                "文档已保存，分段/分片已落库，可直接发布。"
        );
    }

    @Override
    @Transactional
    public DocumentPublishResponse publishDocument(DocumentPublishRequest request) {
        directoryRepo.findByIdAndDeletedFalse(request.directoryId())
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + request.directoryId()));
        if (!documentRepo.existsByDirectoryId(request.directoryId())) {
            throw new IllegalStateException("Directory has no associated documents, cannot publish: " + request.directoryId());
        }
        if (!documentRepo.existsByIdAndDirectoryId(request.documentId(), request.directoryId())) {
            throw new IllegalArgumentException("Document not found in directory: " + request.documentId());
        }
        if (!chunkRepo.existsByDocumentIdAndDeletedFalse(request.documentId())) {
            throw new IllegalStateException("Document has no chunks, cannot publish: " + request.documentId());
        }

        // 标记文档状态
        KbDocumentEntity doc = documentRepo.findById(request.documentId())
                .orElseThrow(() -> new IllegalArgumentException("document not found: " + request.documentId()));
        if (doc.getStatus() == null || !"SAVED".equalsIgnoreCase(doc.getStatus())) {
            throw new IllegalStateException("Document not saved, cannot publish: " + request.documentId());
        }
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

        List<KbIndexChunkMessage> chunkMessages = chunkRepo.findByDocumentIdAndDeletedFalseOrderByCreatedAtAsc(request.documentId()).stream()
                .map(chunk -> new KbIndexChunkMessage(chunk.getId(), chunk.getChunkText(), chunk.getPageNo()))
                .toList();
        rabbitTemplate.convertAndSend(
                KbPublishMqConstants.EXCHANGE,
                KbPublishMqConstants.ROUTING_KEY,
                new KbPublishIndexMessage(
                        request.directoryId(),
                        request.directoryId(),
                        request.documentId(),
                        doc.getSourceName(),
                        version,
                        chunkMessages
                )
        );

        return new DocumentPublishResponse(
                request.documentId(),
                publishId,
                "PROCESSING",
                "知识已进入发布队列（已落库），后续将异步执行向量化入库。"
        );
    }

    private DirectoryDto toDto(KbDirectoryEntity e) {
        int actualCount = Math.toIntExact(documentRepo.countByDirectoryId(e.getId()));
        return new DirectoryDto(e.getId(), e.getName(), actualCount, e.getDescription());
    }

    private DocumentDto toDto(KbDocumentEntity e) {
        ChunkRuleSnapshot rule = loadChunkRule(e.getId());
        return new DocumentDto(
                e.getId(),
                e.getDirectoryId(),
                e.getSourceName(),
                e.getStatus(),
                rule.ruleType(),
                rule.tokenSize(),
                rule.tokenOverlap(),
                rule.minChunk(),
                e.getCreatedAt(),
                e.getUpdatedAt()
        );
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

    private ChunkRuleSnapshot loadChunkRule(String documentId) {
        return chunkRuleRepo.findByIdAndDeletedFalse(documentId)
                .map(rule -> {
                    Map<String, Integer> config = parseIntMap(rule.getConfigJson());
                    return new ChunkRuleSnapshot(
                            rule.getRuleType(),
                            nvl(config.get("tokenSize")),
                            nvl(config.get("tokenOverlap")),
                            nvl(config.get("minChunk"))
                    );
                })
                .orElseGet(() -> new ChunkRuleSnapshot(null, 0, 0, 0));
    }

    private void persistChunkRule(String documentId, ChunkRuleType ruleType, Map<String, Integer> config) {
        if (documentId == null || documentId.isBlank() || ruleType == null) {
            return;
        }
        KbChunkRuleEntity rule = chunkRuleRepo.findById(documentId).orElse(null);
        Instant now = Instant.now();
        if (rule == null) {
            rule = new KbChunkRuleEntity();
            rule.setId(documentId);
            rule.setCreatedAt(now);
        }
        rule.setRuleType(ruleType.name());
        rule.setConfigJson(toJsonObject(config == null ? Map.of() : config));
        rule.setUpdatedAt(now);
        rule.setDeleted(false);
        chunkRuleRepo.save(rule);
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
        return directoryRepo.findByIdAndDeletedFalse(directoryId).map(KbDirectoryEntity::getName).orElse(directoryId);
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
        return directoryRepo.findByIdAndDeletedFalse(scopeId).map(item -> "目录：" + item.getName()).orElse("目录：" + scopeId);
    }

    private List<String> extractKeywords(String question) {
        String q = question == null ? "" : question.trim();
        if (q.isBlank()) {
            return List.of();
        }

        // No in-memory "seed keyword" list: extract keywords purely from the input text.
        // - Prefer Chinese/alpha-numeric tokens
        // - Keep 1~3 distinct keywords in order
        List<String> out = new ArrayList<>();
        String normalized = q.replaceAll("[^\\p{IsHan}A-Za-z0-9]+", " ").trim();
        if (!normalized.isBlank()) {
            String[] tokens = normalized.split("\\s+");
            for (String token : tokens) {
                String t = token.trim();
                if (t.length() < 2 || t.length() > 12) {
                    continue;
                }
                if (out.contains(t)) {
                    continue;
                }
                out.add(t);
                if (out.size() >= 3) {
                    break;
                }
            }
        }
        return out;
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

    private Map<String, Integer> parseIntMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, objectMapper.getTypeFactory().constructMapType(Map.class, String.class, Integer.class));
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private String toJsonObject(Map<String, Integer> map) {
        try {
            return objectMapper.writeValueAsString(map == null ? Map.of() : map);
        } catch (Exception ignored) {
            return "{}";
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

    private record ChunkRuleSnapshot(
            String ruleType,
            Integer tokenSize,
            Integer tokenOverlap,
            Integer minChunk
    ) {
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<PreviewBlockDto> buildSegmentsPreview(String fileName, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            return List.of(new PreviewBlockDto("段落 1", "空文件：" + (fileName == null ? "-" : fileName)));
        }

        // Extract real text from the uploaded file (pdf/doc/docx/txt/md/etc.) for preview.
        String extracted = extractTextForPreview(fileName, contentType, content, 120_000);
        if (extracted == null || extracted.isBlank()) {
            return List.of(
                    new PreviewBlockDto("段落 1", "已接收文件：" + (fileName == null ? "-" : fileName)),
                    new PreviewBlockDto("段落 2", "contentType=" + (contentType == null ? "-" : contentType) + "，大小=" + content.length + " bytes"),
                    new PreviewBlockDto("段落 3", "未能解析出文本内容（可检查文件类型/编码，或后续补充专用解析器）。")
            );
        }

        String normalized = extracted.replace("\r\n", "\n").trim();
        List<String> blocks = new ArrayList<>();

        String[] parts = normalized.split("\n\\s*\n");
        for (String p : parts) {
            String s = p.trim();
            if (!s.isBlank()) {
                blocks.add(s);
            }
        }
        if (blocks.size() < 2) {
            // Some formats (pdf/docx) often have single line breaks: fallback to line/sentence aggregation.
            String[] lines = normalized.split("\n+");
            StringBuilder buf = new StringBuilder();
            for (String line : lines) {
                String s = line.trim();
                if (s.isBlank()) continue;
                if (buf.length() > 0) buf.append("\n");
                buf.append(s);
                if (buf.length() >= 500) {
                    blocks.add(buf.toString().trim());
                    buf.setLength(0);
                }
                if (blocks.size() >= 8) break;
            }
            if (buf.length() > 0 && blocks.size() < 8) {
                blocks.add(buf.toString().trim());
            }
        }
        if (blocks.isEmpty()) {
            blocks.add(normalized);
        }

        List<PreviewBlockDto> out = new ArrayList<>();
        for (String b : blocks) {
            if (out.size() >= 5) break;
            String s = b;
            if (s.length() > 900) s = s.substring(0, 900) + "...";
            out.add(new PreviewBlockDto("段落 " + (out.size() + 1), s));
        }
        return out;
    }

    private void persistSegments(String documentId, List<String> segments) {
        if (documentId == null || documentId.isBlank()) {
            return;
        }
        segmentRepo.deleteByDocumentId(documentId);
        if (segments == null || segments.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        int segNo = 1;
        for (String content : segments) {
            if (content == null || content.isBlank()) continue;
            KbDocumentSegmentEntity e = new KbDocumentSegmentEntity();
            e.setDocumentId(documentId);
            e.setSegNo(segNo++);
            e.setContent(content);
            e.setCreatedAt(now);
            e.setUpdatedAt(now);
            e.setDeleted(false);
            segmentRepo.save(e);
        }
    }

    private void persistChunks(String documentId, String directoryId, ChunkRuleType ruleType, Map<String, Integer> config) {
        if (documentId == null || documentId.isBlank()) {
            return;
        }

        KbDocumentFileEntity file = documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(documentId)
                .orElseThrow(() -> new IllegalArgumentException("document file not found: " + documentId));

        String text = tryReadText(file.getFileName(), file.getContentType(), file.getContent());
        if (text == null || text.isBlank()) {
            // Keep db clean: do not create empty chunks for unsupported files.
            chunkRepo.deleteByDocumentId(documentId);
            return;
        }

        List<String> chunks = buildChunks(ruleType, config == null ? Map.of() : config, text);
        chunkRepo.deleteByDocumentId(documentId);

        Instant now = Instant.now();
        for (String chunkText : chunks) {
            if (chunkText == null || chunkText.isBlank()) {
                continue;
            }
            KbChunkEntity c = new KbChunkEntity();
            c.setId("chunk-" + UUID.randomUUID().toString().substring(0, 8));
            c.setDocumentId(documentId);
            c.setDirectoryId(directoryId);
            c.setChunkText(chunkText);
            c.setPageNo(null);
            c.setChunkRuleType(ruleType == null ? null : ruleType.name());
            c.setCreatedAt(now);
            c.setUpdatedAt(now);
            c.setDeleted(false);
            chunkRepo.save(c);
        }
    }

    private static List<String> buildSegmentBlocks(String fileName, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            return List.of();
        }

        String extracted = extractTextForPreview(fileName, contentType, content, 400_000);
        if (extracted == null || extracted.isBlank()) {
            return List.of();
        }

        String normalized = extracted.replace("\r\n", "\n").trim();
        if (normalized.isBlank()) {
            return List.of();
        }

        // Segmenting rule: pack text into blocks of <= 10K characters (keep paragraph boundaries when possible).
        final int maxChars = 10_000;

        List<String> paragraphs = new ArrayList<>();
        String[] parts = normalized.split("\n\\s*\n");
        for (String p : parts) {
            String s = p.trim();
            if (!s.isBlank()) {
                paragraphs.add(s);
            }
        }

        // If there are no clear paragraphs, fallback to line packing.
        if (paragraphs.size() < 2) {
            paragraphs.clear();
            String[] lines = normalized.split("\n+");
            for (String line : lines) {
                String s = line.trim();
                if (!s.isBlank()) {
                    paragraphs.add(s);
                }
            }
        }

        List<String> blocks = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String para : paragraphs) {
            if (para == null || para.isBlank()) continue;

            // Single paragraph too large: split hard by character count.
            if (para.length() > maxChars) {
                if (buf.length() > 0) {
                    blocks.add(buf.toString().trim());
                    buf.setLength(0);
                }
                int idx = 0;
                while (idx < para.length()) {
                    int end = Math.min(para.length(), idx + maxChars);
                    blocks.add(para.substring(idx, end).trim());
                    idx = end;
                }
                continue;
            }

            int extra = (buf.length() == 0 ? 0 : 2) + para.length();
            if (buf.length() > 0 && buf.length() + extra > maxChars) {
                blocks.add(buf.toString().trim());
                buf.setLength(0);
            }
            if (buf.length() > 0) buf.append("\n\n");
            buf.append(para);
        }
        if (buf.length() > 0) {
            blocks.add(buf.toString().trim());
        }
        return blocks;
    }

    private static List<PreviewBlockDto> toPreviewBlocks(List<String> blocks, int maxBlocks, int maxLen) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        List<PreviewBlockDto> out = new ArrayList<>();
        for (String b : blocks) {
            if (out.size() >= maxBlocks) break;
            String s = b == null ? "" : b.trim();
            if (s.isBlank()) continue;
            if (s.length() > maxLen) {
                s = s.substring(0, maxLen) + "...";
            }
            out.add(new PreviewBlockDto("分段 " + (out.size() + 1), s));
        }
        return out;
    }

    private static List<PreviewBlockDto> toPreviewBlocksAll(List<String> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        List<PreviewBlockDto> out = new ArrayList<>();
        for (String b : blocks) {
            String s = b == null ? "" : b.trim();
            if (s.isBlank()) continue;
            out.add(new PreviewBlockDto("分段 " + (out.size() + 1), s));
        }
        return out;
    }

    private static String tryReadText(String fileName, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            return null;
        }
        // Prefer Tika-based extraction for real uploaded docs (pdf/doc/docx/txt/etc.)
        String extracted = extractTextForPreview(fileName, contentType, content, 400_000);
        if (extracted != null && !extracted.isBlank()) {
            return extracted;
        }
        // Fallback: treat as UTF-8 text if it at least looks readable.
        try {
            String s = new String(content, StandardCharsets.UTF_8).replace("\r\n", "\n").trim();
            return s.isBlank() ? null : s;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String extractTextForPreview(String fileName, String contentType, byte[] content, int maxChars) {
        if (content == null || content.length == 0) {
            return null;
        }
        BodyContentHandler handler = new BodyContentHandler(maxChars);
        try (ByteArrayInputStream in = new ByteArrayInputStream(content)) {
            Metadata metadata = new Metadata();
            if (fileName != null && !fileName.isBlank()) {
                metadata.set(TikaCoreProperties.RESOURCE_NAME_KEY, fileName);
            }
            if (contentType != null && !contentType.isBlank()) {
                metadata.set(Metadata.CONTENT_TYPE, contentType);
            }
            AutoDetectParser parser = new AutoDetectParser();
            parser.parse(in, handler, metadata, new ParseContext());
        } catch (SAXException e) {
            // Usually means the write limit was reached; we can still use what we already extracted.
        } catch (Exception ignored) {
            return null;
        }
        String out = handler.toString();
        if (out == null) return null;
        String normalized = out.replace("\u0000", "").replace("\r\n", "\n").trim();
        return normalized.isBlank() ? null : normalized;
    }

    private static List<String> buildChunks(ChunkRuleType ruleType, Map<String, Integer> config, String text) {
        String normalized = text == null ? "" : text.replace("\r\n", "\n").trim();
        if (normalized.isBlank()) {
            return List.of();
        }
        int tokenSize = Math.max(50, nvl(config.get("tokenSize")));
        int overlap = Math.max(0, nvl(config.get("tokenOverlap")));
        int minChunk = Math.max(1, nvl(config.get("minChunk")));

        ChunkRuleType rt = ruleType == null ? ChunkRuleType.TOKEN : ruleType;
        return switch (rt) {
            case PARAGRAPH -> chunkByParagraph(normalized, tokenSize, minChunk);
            case SENTENCE -> chunkBySentence(normalized, tokenSize, minChunk);
            case HEADING -> chunkByHeading(normalized, tokenSize, minChunk);
            case RECURSIVE -> chunkByRecursive(normalized, tokenSize, minChunk);
            case PARENT_CHILD -> chunkByParentChild(normalized, tokenSize, minChunk);
            case TOKEN -> chunkByToken(normalized, tokenSize, overlap, minChunk);
        };
    }

    private static List<String> chunkByToken(String text, int tokenSize, int overlap, int minChunk) {
        List<String> tokens = tokenize(text);
        if (tokens.isEmpty()) {
            return List.of();
        }
        int step = Math.max(1, tokenSize - overlap);
        List<String> out = new ArrayList<>();
        for (int start = 0; start < tokens.size(); start += step) {
            int end = Math.min(tokens.size(), start + tokenSize);
            if (end - start < minChunk) {
                break;
            }
            out.add(String.join("", tokens.subList(start, end)));
        }
        return out;
    }

    private static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int len = Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                i += len;
                continue;
            }
            // Han char: one token
            if (Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN) {
                out.add(new String(Character.toChars(cp)));
                i += len;
                continue;
            }
            // Alnum run: one token
            if (Character.isLetterOrDigit(cp)) {
                int j = i + len;
                while (j < text.length()) {
                    int cp2 = text.codePointAt(j);
                    if (!Character.isLetterOrDigit(cp2)) {
                        break;
                    }
                    j += Character.charCount(cp2);
                }
                out.add(text.substring(i, j));
                i = j;
                continue;
            }
            // Other symbol as its own token
            out.add(new String(Character.toChars(cp)));
            i += len;
        }
        return out;
    }

    private static List<String> chunkByParagraph(String text, int tokenSize, int minChunk) {
        String[] parts = text.split("\n\\s*\n");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String s = p.trim();
            if (s.isBlank()) {
                continue;
            }
            if (tokenize(s).size() <= tokenSize) {
                out.add(s);
            } else {
                out.addAll(chunkByToken(s, tokenSize, Math.max(0, tokenSize / 5), minChunk));
            }
        }
        return out;
    }

    private static List<String> chunkBySentence(String text, int tokenSize, int minChunk) {
        String[] parts = text.split("(?<=[。！？!?])\\s+|\\n+");
        List<String> out = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String p : parts) {
            String s = p.trim();
            if (s.isBlank()) {
                continue;
            }
            if (buf.length() == 0) {
                buf.append(s);
            } else {
                buf.append(" ").append(s);
            }
            if (tokenize(buf.toString()).size() >= tokenSize) {
                out.add(buf.toString().trim());
                buf.setLength(0);
            }
        }
        if (buf.length() > 0) {
            out.add(buf.toString().trim());
        }
        // ensure minChunk (token count) by splitting too-short lines away
        return out.stream().filter(x -> tokenize(x).size() >= minChunk).toList();
    }

    private static List<String> chunkByHeading(String text, int tokenSize, int minChunk) {
        String[] lines = text.split("\n");
        List<String> blocks = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String line : lines) {
            String s = line.trim();
            boolean isHeading = s.startsWith("#")
                    || s.matches("^第[一二三四五六七八九十0-9]+[章节篇].*");
            if (isHeading && buf.length() > 0) {
                blocks.add(buf.toString().trim());
                buf.setLength(0);
            }
            if (!s.isBlank()) {
                buf.append(s).append("\n");
            }
        }
        if (buf.length() > 0) {
            blocks.add(buf.toString().trim());
        }
        List<String> out = new ArrayList<>();
        for (String b : blocks) {
            if (tokenize(b).size() <= tokenSize) {
                out.add(b);
            } else {
                out.addAll(chunkByParagraph(b, tokenSize, minChunk));
            }
        }
        return out;
    }

    private static List<String> chunkByRecursive(String text, int tokenSize, int minChunk) {
        List<String> byHeading = chunkByHeading(text, tokenSize, minChunk);
        if (!byHeading.isEmpty()) {
            return byHeading;
        }
        List<String> byParagraph = chunkByParagraph(text, tokenSize, minChunk);
        if (!byParagraph.isEmpty()) {
            return byParagraph;
        }
        return chunkByToken(text, tokenSize, Math.max(0, tokenSize / 5), minChunk);
    }

    private static List<String> chunkByParentChild(String text, int tokenSize, int minChunk) {
        // Preview-level parent/child: use paragraphs as parents; token-chunk each parent as children.
        String[] parents = text.split("\n\\s*\n");
        List<String> out = new ArrayList<>();
        int parentNo = 1;
        for (String p : parents) {
            String parent = p.trim();
            if (parent.isBlank()) {
                continue;
            }
            List<String> children = tokenize(parent).size() <= tokenSize
                    ? List.of(parent)
                    : chunkByToken(parent, tokenSize, Math.max(0, tokenSize / 6), minChunk);
            for (int i = 0; i < children.size(); i++) {
                out.add("[P" + parentNo + "]-C" + (i + 1) + ": " + children.get(i));
            }
            parentNo++;
        }
        return out;
    }
}
