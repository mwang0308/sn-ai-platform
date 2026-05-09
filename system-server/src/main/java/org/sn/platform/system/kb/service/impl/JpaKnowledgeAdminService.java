package org.sn.platform.system.kb.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ibm.icu.text.BreakIterator;

import java.io.ByteArrayInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import java.util.HexFormat;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Paragraph;
import org.apache.poi.hwpf.usermodel.Range;
import org.apache.poi.hwpf.usermodel.Table;
import org.apache.poi.hwpf.usermodel.TableIterator;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.sn.platform.common.kb.FrontIndexChunk;
import org.sn.platform.common.kb.FrontIndexChunkBuilders;
import org.sn.platform.common.kb.FrontIndexRuleType;
import org.sn.platform.common.mq.KbDocumentSegmentMessage;
import org.sn.platform.common.mq.KbIndexChunkMessage;
import org.sn.platform.common.mq.KbPublishIndexMessage;
import org.sn.platform.common.mq.KbPublishMqConstants;
import org.sn.platform.system.kb.dto.ChunkPreviewRequest;
import org.sn.platform.system.kb.dto.ChunkPreviewResponse;
import org.sn.platform.system.kb.dto.ChunkTextQueryRequest;
import org.sn.platform.system.kb.dto.ChunkingMode;
import org.sn.platform.system.kb.dto.ChunkRuleType;
import org.sn.platform.system.kb.dto.CreateDirectoryRequest;
import org.sn.platform.system.kb.dto.DirectoryDto;
import org.sn.platform.system.kb.dto.DocumentPublishRequest;
import org.sn.platform.system.kb.dto.DocumentPublishResponse;
import org.sn.platform.system.kb.dto.DocumentSaveRequest;
import org.sn.platform.system.kb.dto.DocumentSaveResponse;
import org.sn.platform.system.kb.dto.DocumentDto;
import org.sn.platform.system.kb.dto.DocumentFilePayload;
import org.sn.platform.system.kb.dto.DocumentSegmentDto;
import org.sn.platform.system.kb.dto.DocumentUploadRequest;
import org.sn.platform.system.kb.dto.DocumentUploadResponse;
import org.sn.platform.system.kb.dto.FileRetrievalMode;
import org.sn.platform.system.kb.dto.HotwordDto;
import org.sn.platform.system.kb.dto.HotwordRecordRequest;
import org.sn.platform.system.kb.dto.HotwordRecordResponse;
import org.sn.platform.system.kb.dto.LatestSavedDocumentDto;
import org.sn.platform.system.kb.dto.PreviewBlockDto;
import org.sn.platform.system.kb.dto.PublishTaskDto;
import org.sn.platform.system.kb.dto.PublishTaskStatusUpdateRequest;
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
import org.sn.platform.system.kb.storage.DocumentFileStorage;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;
import org.xml.sax.SAXException;

@Service
@Primary
public class JpaKnowledgeAdminService implements KnowledgeAdminService {

    private static final String DOCUMENT_FILE_PATH_TEMPLATE = "/api/kb/documents/%s/file";
    private static final String MINERU_EXECUTABLE_ENV = "MINERU_OPEN_API_BIN";
    private static final String DEFAULT_MINERU_EXECUTABLE = "C:\\Users\\Administrator.DESKTOP-1LC6Q5F\\.mineru\\bin\\mineru-open-api.exe";
    private static final long MINERU_TIMEOUT_SECONDS = 90L;

    private static final Logger log = LoggerFactory.getLogger(JpaKnowledgeAdminService.class);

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
    private final RestClient agentIndexRestClient;
    private final DocumentFileStorage documentFileStorage;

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
            RabbitTemplate rabbitTemplate,
            DocumentFileStorage documentFileStorage,
            @Value("${sn.ai-agent.index-base-url:http://127.0.0.1:7773}") String aiAgentIndexBaseUrl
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
        this.documentFileStorage = documentFileStorage;
        this.agentIndexRestClient = RestClient.builder()
                .baseUrl(aiAgentIndexBaseUrl)
                .build();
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
        log.info("[KnowledgeAdminService] 记录热词 question={} directoryId={} keywords={}",
                trim(question, 160), request.directoryId(), keywords);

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
        HotwordRecordResponse response = new HotwordRecordResponse(question, keywords);
        log.info("[KnowledgeAdminService] 热词记录完成 question={} keywordsCount={}", trim(question, 160), keywords.size());
        return response;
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
        log.info("[知识库管理] 开始生成上传预览 directoryId={} fileName={} contentType={} uploadSize={}",
                directoryId.trim(), fileName, file.getContentType(), file.getSize());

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
                log.warn("[知识库管理] 上传预览检测到重复文件 directoryId={} fileName={} sha256={}",
                        directoryId.trim(), fileName, sha256);
                throw new IllegalStateException("Duplicate file already exists in this knowledge base: " + fileName);
            }
        }

        // IMPORTANT: do not persist anything at preview stage.
        List<String> segmentBlocks = buildSegmentBlocks(fileName, file.getContentType(), content);
        log.info("[知识库管理] 上传预览生成完成 directoryId={} fileName={} fileSize={} sha256={} segmentCount={}",
                directoryId.trim(), fileName, content.length, sha256, segmentBlocks.size());
        return new DocumentUploadResponse(
                null,
                directoryId.trim(),
                fileName,
                null,
                toPreviewBlocksAll(segmentBlocks)
        );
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
        log.info("[知识库管理] 开始提交上传文件 directoryId={} documentId={} fileName={} contentType={} uploadSize={}",
                directoryId.trim(), docId, fileName, file.getContentType(), file.getSize());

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
                log.warn("[知识库管理] 提交上传检测到重复文件 directoryId={} documentId={} fileName={} sha256={}",
                        directoryId.trim(), docId, fileName, sha256);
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
        DocumentFileStorage.StoredObject storedObject = documentFileStorage.store(docId, fileName, file.getContentType(), content);
        f.setStorageBucket(storedObject.bucket());
        f.setStorageObjectKey(storedObject.objectKey());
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
        log.info("[知识库管理] 提交上传完成 directoryId={} documentId={} fileName={} fileSize={} sha256={} bucket={} objectKey={} segmentCount={} directoryDocCount={}",
                directoryId.trim(), docId, fileName, content.length, sha256, storedObject.bucket(), storedObject.objectKey(), blocks.size(), dir.getDocCount());

        // Return full segments so UI can display complete preview after save/commit.
        return new DocumentUploadResponse(
                docId,
                directoryId.trim(),
                fileName,
                buildDocumentFileUrl(docId),
                toPreviewBlocksAll(blocks)
        );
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
        byte[] content = loadFileContent(file);
        List<String> blocks = buildSegmentBlocks(file.getFileName(), file.getContentType(), content);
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
        List<KbChunkEntity> chunks = chunkRepo.findTop50ByDocumentIdAndDeletedFalseOrderByChunkOrderAscCreatedAtAsc(docId);
        List<PreviewBlockDto> out = new ArrayList<>();
        int i = 1;
        for (KbChunkEntity c : chunks) {
            String role = c.getChunkRole();
            String parentRef = "parent".equalsIgnoreCase(role) ? c.getId() : c.getParentChunkId();
            out.add(new PreviewBlockDto(
                    previewTitle(c.getChunkRuleType(), role, i),
                    c.getChunkText() == null ? "" : c.getChunkText(),
                    role,
                    parentRef
            ));
            i++;
        }
        return out;
    }

    @Override
    public Map<String, String> loadChunkTexts(ChunkTextQueryRequest request) {
        if (request == null || request.chunkIds() == null || request.chunkIds().isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new java.util.LinkedHashMap<>();
        chunkRepo.findAllById(request.chunkIds()).stream()
                .filter(Objects::nonNull)
                .filter(chunk -> !chunk.isDeleted())
                .forEach(chunk -> out.put(chunk.getId(), chunk.getChunkText() == null ? "" : chunk.getChunkText()));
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
    public DocumentFilePayload loadDocumentFile(String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        String docId = documentId.trim();
        documentRepo.findById(docId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + documentId));
        KbDocumentFileEntity file = documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(docId)
                .orElseThrow(() -> new IllegalArgumentException("document file not found: " + documentId));
        return new DocumentFilePayload(
                file.getFileName(),
                file.getContentType(),
                loadFileContent(file)
        );
    }

    @Override
    @Transactional
    public void deleteDocument(String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        String docId = documentId.trim();
        KbDocumentEntity doc = documentRepo.findById(docId).orElse(null);
        log.info("[知识库管理] 开始删除知识 documentId={} localDocumentExists={}", docId, doc != null);

        try {
            deleteVectorIndexByDocumentId(docId);
        } catch (Exception e) {
            log.error(e.getMessage());
        }


        int fileCount = documentFileRepo.findAllByDocumentIdOrderByIdDesc(docId).size();
        segmentRepo.deleteByDocumentId(docId);
        chunkRepo.deleteByDocumentId(docId);
        chunkRuleRepo.deleteByDocumentId(docId);
        for (KbDocumentFileEntity file : documentFileRepo.findAllByDocumentIdOrderByIdDesc(docId)) {
            documentFileStorage.delete(file);
            documentFileRepo.delete(file);
        }
        if (doc != null) {
            documentRepo.deleteById(docId);
            refreshDirectoryDocCount(doc.getDirectoryId());
        }
        log.info("[知识库管理] 删除知识完成 documentId={} deletedFileRecords={} deletedLocalDocument={}",
                docId, fileCount, doc != null);
    }

    private void deleteVectorIndexByDocumentId(String documentId) {
        try {
            log.info("[知识库管理] 开始删除向量索引 documentId={}", documentId);
            agentIndexRestClient.post()
                    .uri("/internal/index/delete-document")
                    .body(Map.of("documentId", documentId))
                    .retrieve()
                    .toBodilessEntity();
            log.info("[知识库管理] 删除向量索引完成 documentId={}", documentId);
        } catch (RestClientResponseException ex) {
            if (isVectorDocumentMissing(ex)) {
                log.info("[知识库管理] 向量索引不存在，继续删除数据库数据 documentId={} status={} body={}",
                        documentId, ex.getStatusCode(), trim(ex.getResponseBodyAsString(), 200));
                return;
            }
            log.error("[知识库管理] 删除向量索引失败 documentId={} status={} body={} error={}",
                    documentId, ex.getStatusCode(), trim(ex.getResponseBodyAsString(), 200), ex.getMessage(), ex);
            throw new IllegalStateException("Failed to delete vector index for document: " + documentId, ex);
        } catch (RestClientException ex) {
            log.error("[知识库管理] 删除向量索引调用异常 documentId={} error={}", documentId, ex.getMessage(), ex);
            throw new IllegalStateException("Failed to delete vector index for document: " + documentId, ex);
        }
    }

    private static boolean isVectorDocumentMissing(RestClientResponseException ex) {
        if (ex == null) {
            return false;
        }
        int status = ex.getStatusCode().value();
        if (status == 404) {
            return true;
        }
        String message = ((ex.getResponseBodyAsString() == null ? "" : ex.getResponseBodyAsString()) + " " + ex.getMessage())
                .toLowerCase();
        return message.contains("not found")
                || message.contains("no data")
                || message.contains("no rows")
                || message.contains("does not exist")
                || message.contains("not exist")
                || message.contains("missing")
                || message.contains("未找到")
                || message.contains("不存在")
                || message.contains("没有找到");
    }

    private void refreshDirectoryDocCount(String directoryId) {
        if (directoryId == null || directoryId.isBlank()) {
            return;
        }
        directoryRepo.findByIdAndDeletedFalse(directoryId).ifPresent(directory -> {
            int actualCount = Math.toIntExact(documentRepo.countByDirectoryId(directoryId));
            directory.setDocCount(Math.max(0, actualCount));
            directory.setUpdatedAt(Instant.now());
            directoryRepo.save(directory);
            log.info("[知识库管理] 目录文档数量已刷新 directoryId={} actualDocCount={}", directoryId, actualCount);
        });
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

        byte[] content = loadFileContent(file);
        boolean usePdfStructuredBlocks = shouldUsePdfStructuredBlocks(request.chunkingMode(), file.getFileName(), file.getContentType());
        List<String> structuredBlocks = usePdfStructuredBlocks
                ? extractStructuredBlocks(file.getFileName(), file.getContentType(), content)
                : List.of();
        String text = resolveChunkingText(file.getFileName(), file.getContentType(), content, structuredBlocks, usePdfStructuredBlocks);
        if (text == null) {
            Map<String, Object> config = request.config() == null ? Map.of() : request.config();
            List<PreviewBlockDto> previews = List.of(
                    new PreviewBlockDto("chunk-1", "当前文件类型暂不支持分片预览：" + file.getFileName()),
                    new PreviewBlockDto("chunk-2", "contentType=" + (file.getContentType() == null ? "-" : file.getContentType())),
                    new PreviewBlockDto("chunk-3", "你仍然可以保存并发布；后续可扩展 PDF/DOCX 解析器。")
            );
            return new ChunkPreviewResponse(
                    documentId,
                    request.chunkingMode(),
                    request.frontIndexType(),
                    request.fileRetrievalMode(),
                    config,
                    previews,
                    previews.size()
            );
        }

        Map<String, Object> config = request.config() == null ? Map.of() : request.config();
        List<PreviewBlockDto> previews = buildChunkPreviewBlocks(request.chunkingMode(), config, text, structuredBlocks);
        return new ChunkPreviewResponse(
                documentId,
                request.chunkingMode(),
                request.frontIndexType(),
                request.fileRetrievalMode(),
                config,
                previews,
                previews.size()
        );
    }

    @Override
    @Transactional
    public DocumentSaveResponse saveDocument(DocumentSaveRequest request) {
        log.info("[知识库管理] 开始保存知识 documentId={} directoryId={} fileName={} chunkingMode={} frontIndexType={} fileRetrievalMode={} config={}",
                request.documentId(), request.directoryId(), request.fileName(), request.chunkingMode(), request.frontIndexType(), request.fileRetrievalMode(), request.config());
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

        persistChunkRule(docId, request.chunkingMode(), request.frontIndexType(), request.fileRetrievalMode(), request.config());

        // Persist source chunks based on the selected chunking mode so preview/save/publish stay aligned.
        persistChunks(docId, request.directoryId(), request.chunkingMode(), request.config());

        // Persist segments after save (requirement: do not store segments at upload time).
        documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(docId).ifPresent(file -> {
            List<String> blocks = buildSegmentBlocks(file.getFileName(), file.getContentType(), loadFileContent(file));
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
        log.info("[知识库管理] 保存知识完成 documentId={} directoryId={} isNew={} previousStatus={} previousDirectoryId={} counted={}",
                request.documentId(), request.directoryId(), isNew, previousStatus, previousDirectoryId, shouldCount);

        return new DocumentSaveResponse(
                request.documentId(),
                "SAVED",
                "文档已保存，分段/分片已落库，可直接发布。"
        );
    }

    @Override
    @Transactional
    public DocumentPublishResponse publishDocument(DocumentPublishRequest request) {
        log.info("[知识库管理] 开始发布知识 documentId={} directoryId={} chunkingMode={} frontIndexType={} fileRetrievalMode={} config={}",
                request.documentId(), request.directoryId(), request.chunkingMode(), request.frontIndexType(), request.fileRetrievalMode(), request.config());
        directoryRepo.findByIdAndDeletedFalse(request.directoryId())
                .orElseThrow(() -> new IllegalArgumentException("Directory not found: " + request.directoryId()));
        if (!documentRepo.existsByDirectoryId(request.directoryId())) {
            throw new IllegalStateException("Directory has no associated documents, cannot publish: " + request.directoryId());
        }
        if (!documentRepo.existsByIdAndDirectoryId(request.documentId(), request.directoryId())) {
            throw new IllegalArgumentException("Document not found in directory: " + request.documentId());
        }
        // 标记文档状态
        KbDocumentEntity doc = documentRepo.findById(request.documentId())
                .orElseThrow(() -> new IllegalArgumentException("document not found: " + request.documentId()));
        String currentStatus = doc.getStatus() == null ? "" : doc.getStatus().trim();
        if (!"SAVED".equalsIgnoreCase(currentStatus) && !"PUBLISHED".equalsIgnoreCase(currentStatus)) {
            throw new IllegalStateException("Document status does not allow publish: " + request.documentId() + " status=" + currentStatus);
        }
        persistChunkRule(request.documentId(), request.chunkingMode(), request.frontIndexType(), request.fileRetrievalMode(), request.config());
        persistChunks(request.documentId(), request.directoryId(), request.chunkingMode(), request.config());
        if (!chunkRepo.existsByDocumentIdAndDeletedFalse(request.documentId())) {
            throw new IllegalStateException("Document has no chunks, cannot publish: " + request.documentId());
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

        List<KbIndexChunkMessage> chunkMessages = chunkRepo.findByDocumentIdAndDeletedFalseOrderByChunkOrderAscCreatedAtAsc(request.documentId()).stream()
                .map(chunk -> new KbIndexChunkMessage(
                        chunk.getId(),
                        chunk.getChunkText(),
                        chunk.getPageNo(),
                        chunk.getChunkRole(),
                        chunk.getParentChunkId(),
                        chunk.getChunkOrder()))
                .toList();
        List<KbDocumentSegmentMessage> segmentMessages = segmentRepo.findByDocumentIdAndDeletedFalseOrderBySegNoAsc(request.documentId()).stream()
                .map(segment -> new KbDocumentSegmentMessage(segment.getSegNo(), segment.getContent()))
                .toList();
        log.info("[知识库管理] 发布消息准备完成 documentId={} directoryId={} version={} taskId={} chunks={} segments={}",
                request.documentId(), request.directoryId(), version, task.getTaskId(), chunkMessages.size(), segmentMessages.size());
        rabbitTemplate.convertAndSend(
                KbPublishMqConstants.EXCHANGE,
                KbPublishMqConstants.ROUTING_KEY,
                new KbPublishIndexMessage(
                        task.getTaskId(),
                        request.directoryId(),
                        request.directoryId(),
                        request.documentId(),
                        doc.getSourceName(),
                        version,
                        request.frontIndexType().name(),
                        extractIntMap(request.config()),
                        segmentMessages,
                        chunkMessages
                )
        );
        log.info("[知识库管理] 发布消息已发送 documentId={} exchange={} routingKey={} version={} taskId={}",
                request.documentId(), KbPublishMqConstants.EXCHANGE, KbPublishMqConstants.ROUTING_KEY, version, task.getTaskId());

        return new DocumentPublishResponse(
                request.documentId(),
                task.getTaskId(),
                "PROCESSING",
                "知识已进入发布队列（已落库），后续将异步执行向量化入库。"
        );
    }

    @Override
    @Transactional
    public void updatePublishTaskStatus(PublishTaskStatusUpdateRequest request) {
        String taskStatus = request.status() == null ? "" : request.status().trim().toUpperCase();
        KbPublishTaskEntity task = publishTaskRepo.findById(request.taskId())
                .orElseThrow(() -> new IllegalArgumentException("Publish task not found: " + request.taskId()));
        KbDocumentEntity doc = documentRepo.findById(request.documentId())
                .orElseThrow(() -> new IllegalArgumentException("Document not found: " + request.documentId()));

        task.setStatus(taskStatus);
        publishTaskRepo.save(task);

        if ("SUCCESS".equals(taskStatus)) {
            doc.setStatus("PUBLISHED");
        } else if ("FAILED".equals(taskStatus)) {
            doc.setStatus("SAVED");
        } else {
            doc.setStatus("PUBLISHING");
        }
        doc.setUpdatedAt(Instant.now());
        documentRepo.save(doc);

        log.info("[知识库管理] 发布任务状态已回写 taskId={} documentId={} taskStatus={} documentStatus={} message={}",
                request.taskId(), request.documentId(), taskStatus, doc.getStatus(), trim(request.message(), 200));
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
                buildDocumentFileUrl(e.getId()),
                e.getStatus(),
                rule.frontIndexType(),
                rule.chunkingMode(),
                rule.frontIndexType(),
                rule.fileRetrievalMode(),
                            rule.config(),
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
                e.getRetrievalMode(),
                e.getFileRetrievalMode(),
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
        return chunkRuleRepo.findByDocumentIdAndDeletedFalse(documentId)
                .map(rule -> {
                    Map<String, Object> rawConfig = parseObjectMap(rule.getConfigJson());
                    return new ChunkRuleSnapshot(
                            asText(rawConfig.get("chunkingMode"), "SIZE"),
                            rule.getRuleType(),
                            asText(rawConfig.get("fileRetrievalMode"), "SEGMENT_LOCATE"),
                            rawConfig
                    );
                })
                .orElseGet(() -> new ChunkRuleSnapshot("SIZE", null, "SEGMENT_LOCATE", Map.of()));
    }

    private void persistChunkRule(
            String documentId,
            ChunkingMode chunkingMode,
            ChunkRuleType frontIndexType,
            FileRetrievalMode fileRetrievalMode,
            Map<String, Object> config
    ) {
        if (documentId == null || documentId.isBlank() || frontIndexType == null) {
            return;
        }
        KbChunkRuleEntity rule = chunkRuleRepo.findByDocumentId(documentId).orElse(null);
        Instant now = Instant.now();
        if (rule == null) {
            rule = new KbChunkRuleEntity();
            rule.setId("rule-" + UUID.randomUUID().toString().substring(0, 8));
            rule.setCreatedAt(now);
        }
        rule.setDocumentId(documentId);
        rule.setRuleType(frontIndexType.name());
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("chunkingMode", chunkingMode == null ? ChunkingMode.SIZE.name() : chunkingMode.name());
        payload.put("fileRetrievalMode", fileRetrievalMode == null ? FileRetrievalMode.SEGMENT_LOCATE.name() : fileRetrievalMode.name());
        payload.putAll(config == null ? Map.of() : config);
        rule.setConfigJson(toJsonObject(payload));
        rule.setUpdatedAt(now);
        rule.setDeleted(false);
        chunkRuleRepo.save(rule);
    }

    private KbRetrievalStrategyEntity toEntity(SaveRetrievalStrategyRequest request) {
        String scopeType = normalizeScopeType(request.scopeType());
        KbRetrievalStrategyEntity e = new KbRetrievalStrategyEntity();
        e.setStrategyCode(request.strategyCode());
        e.setName(request.name());
        e.setRetrievalMode(request.retrievalMode().name());
        e.setFileRetrievalMode(request.fileRetrievalMode() == null ? null : request.fileRetrievalMode().name());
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

    private Map<String, Object> parseObjectMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, objectMapper.getTypeFactory().constructMapType(Map.class, String.class, Object.class));
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private Map<String, Integer> extractIntMap(Map<String, ?> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        raw.forEach((key, value) -> {
            if (value instanceof Number number) {
                out.put(key, number.intValue());
            }
        });
        return out;
    }

    private String toJsonObject(Map<String, ?> map) {
        try {
            return objectMapper.writeValueAsString(map == null ? Map.of() : map);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private static String asText(Object value, String defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        String text = String.valueOf(value).trim();
        return text.isBlank() ? defaultValue : text;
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

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }

    private record ChunkRuleSnapshot(
            String chunkingMode,
            String frontIndexType,
            String fileRetrievalMode,
            Map<String, Object> config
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
            log.info("[知识库管理] 文档没有可持久化分段，已清理旧分段 documentId={}", documentId);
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
        log.info("[知识库管理] 文档分段已持久化 documentId={} segmentCount={}", documentId, segNo - 1);
    }

    private void persistChunks(String documentId, String directoryId, ChunkingMode chunkingMode, Map<String, Object> config) {
        if (documentId == null || documentId.isBlank()) {
            return;
        }

        KbDocumentFileEntity file = documentFileRepo.findTop1ByDocumentIdOrderByIdDesc(documentId)
                .orElseThrow(() -> new IllegalArgumentException("document file not found: " + documentId));

        byte[] content = loadFileContent(file);
        boolean usePdfStructuredBlocks = shouldUsePdfStructuredBlocks(chunkingMode, file.getFileName(), file.getContentType());
        List<String> structuredBlocks = usePdfStructuredBlocks
                ? extractStructuredBlocks(file.getFileName(), file.getContentType(), content)
                : List.of();
        String text = resolveChunkingText(file.getFileName(), file.getContentType(), content, structuredBlocks, usePdfStructuredBlocks);
        if (text == null || text.isBlank()) {
            // Keep db clean: do not create empty chunks for unsupported files.
            chunkRepo.deleteByDocumentId(documentId);
            log.warn("[知识库管理] 文档未解析出可分片文本，已清理旧分片 documentId={} fileName={} contentType={}",
                    documentId, file.getFileName(), file.getContentType());
            return;
        }

        List<FrontIndexChunk> chunks = buildChunkSourceChunks(chunkingMode, config, text, structuredBlocks);
        chunkRepo.deleteByDocumentId(documentId);
        log.info("[知识库管理] 开始持久化文档分片 documentId={} directoryId={} chunkingMode={} generatedChunks={} textLength={}",
                documentId, directoryId, chunkingMode, chunks.size(), text.length());

        Instant now = Instant.now();
        Map<String, String> parentRefToId = new java.util.HashMap<>();
        for (FrontIndexChunk chunk : chunks) {
            String chunkText = chunk.text();
            if (chunkText == null || chunkText.isBlank()) {
                continue;
            }
            KbChunkEntity c = new KbChunkEntity();
            String chunkId = "chunk-" + UUID.randomUUID().toString().substring(0, 8);
            c.setId(chunkId);
            c.setDocumentId(documentId);
            c.setDirectoryId(directoryId);
            c.setChunkText(chunkText);
            c.setPageNo(null);
            c.setChunkRuleType(chunkingMode == null ? null : chunkingMode.name());
            c.setChunkRole(chunk.chunkRole());
            c.setChunkOrder(chunk.orderNo());
            if ("parent".equalsIgnoreCase(chunk.chunkRole()) && chunk.parentRef() != null && !chunk.parentRef().isBlank()) {
                parentRefToId.put(chunk.parentRef(), chunkId);
            }
            if ("child".equalsIgnoreCase(chunk.chunkRole()) && chunk.parentRef() != null) {
                c.setParentChunkId(parentRefToId.get(chunk.parentRef()));
            }
            c.setCreatedAt(now);
            c.setUpdatedAt(now);
            c.setDeleted(false);
            chunkRepo.save(c);
        }
        log.info("[知识库管理] 文档分片已持久化 documentId={} directoryId={} savedChunks={} chunkingMode={}",
                documentId, directoryId, chunkRepo.countByDocumentIdAndDeletedFalse(documentId), chunkingMode);
    }

    private static List<FrontIndexChunk> buildChunkSourceChunks(ChunkingMode chunkingMode, Map<String, Object> config, String text) {
        return buildChunkSourceChunks(chunkingMode, config, text, List.of());
    }

    private static List<FrontIndexChunk> buildChunkSourceChunks(ChunkingMode chunkingMode, Map<String, Object> config, String text, List<String> structuredBlocks) {
        String normalized = text == null ? "" : text.replace("\r\n", "\n").trim();
        if (normalized.isBlank()) {
            return List.of();
        }
        ChunkingMode actualMode = chunkingMode == null ? ChunkingMode.SIZE : chunkingMode;
        return switch (actualMode) {
            case SENTENCE -> buildSentenceSourceChunks(normalized, config);
            case RECURSIVE -> buildRecursiveSourceChunks(normalized, config);
            case DOCUMENT_STRUCTURE -> hasStructuredBlocks(structuredBlocks)
                    ? buildStructureSourceChunks(structuredBlocks, normalized, config)
                    : buildStructureSourceChunks(normalized, config);
            case DELIMITER -> buildDelimiterSourceChunks(normalized, config);
            case PARENT_CHILD -> hasStructuredBlocks(structuredBlocks)
                    ? buildParentChildSourceChunks(structuredBlocks, normalized, config)
                    : buildParentChildSourceChunks(normalized, config);
            case SIZE -> buildFixedSizeSourceChunks(normalized, config);
        };
    }

    private static List<PreviewBlockDto> buildChunkPreviewBlocks(ChunkingMode chunkingMode, Map<String, Object> config, String text) {
        return buildChunkPreviewBlocks(chunkingMode, config, text, List.of());
    }

    private static List<PreviewBlockDto> buildChunkPreviewBlocks(ChunkingMode chunkingMode, Map<String, Object> config, String text, List<String> structuredBlocks) {
        String normalized = text == null ? "" : text.replace("\r\n", "\n").trim();
        if (normalized.isBlank()) {
            return List.of(new PreviewBlockDto("分片 1", "文档内容为空，无法生成分片预览。"));
        }
        ChunkingMode actualMode = chunkingMode == null ? ChunkingMode.SIZE : chunkingMode;
        return switch (actualMode) {
            case SENTENCE -> buildSentencePreviewBlocks(normalized, config);
            case RECURSIVE -> buildRecursivePreviewBlocks(normalized, config);
            case DOCUMENT_STRUCTURE -> hasStructuredBlocks(structuredBlocks)
                    ? buildStructurePreviewBlocks(structuredBlocks, normalized, config)
                    : buildStructurePreviewBlocks(normalized, config);
            case DELIMITER -> buildDelimiterPreviewBlocks(normalized, config);
            case PARENT_CHILD -> hasStructuredBlocks(structuredBlocks)
                    ? buildParentChildPreviewBlocks(structuredBlocks, normalized, config)
                    : buildParentChildPreviewBlocks(normalized, config);
            case SIZE -> buildFixedSizePreviewBlocks(normalized, config, "定长分片 ");
        };
    }

    private static List<FrontIndexChunk> buildSentenceSourceChunks(String text, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1200);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> sentences = splitSentences(text);
        if (sentences.isEmpty()) {
            return buildFixedSizeSourceChunks(text, config);
        }
        return toSourceChunks(extractSentenceBlocks(sentences, targetSize, minLength), null);
    }

    private static List<FrontIndexChunk> buildFixedSizeSourceChunks(String text, Map<String, Object> config) {
        int chunkSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1200);
        int chunkOverlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 160);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> blocks = new ArrayList<>();
        appendSlicedBlocks(blocks, text, chunkSize, chunkOverlap, minLength);
        return toSourceChunks(blocks, null);
    }

    private static List<FrontIndexChunk> buildRecursiveSourceChunks(String text, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1200);
        int overlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 160);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> paragraphs = splitParagraphs(text);
        if (paragraphs.isEmpty()) {
            return buildFixedSizeSourceChunks(text, config);
        }
        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            if (paragraph.length() > targetSize) {
                flushRecursiveBuffer(blocks, current, targetSize, overlap, minLength);
                List<String> sentences = splitSentences(paragraph);
                if (sentences.size() > 1) {
                    blocks.addAll(extractSentenceBlocks(sentences, targetSize, minLength));
                } else {
                    appendSlicedBlocks(blocks, paragraph, targetSize, overlap, minLength);
                }
                continue;
            }
            int extra = current.length() == 0 ? paragraph.length() : paragraph.length() + 2;
            if (current.length() > 0 && current.length() + extra > targetSize) {
                flushRecursiveBuffer(blocks, current, targetSize, overlap, minLength);
            }
            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(paragraph);
        }
        flushRecursiveBuffer(blocks, current, targetSize, overlap, minLength);
        return toSourceChunks(blocks, null);
    }

    private static List<FrontIndexChunk> buildStructureSourceChunks(String text, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1600);
        int overlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 120);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> sections = splitStructureSections(text);
        if (sections.size() < 2) {
            return buildRecursiveSourceChunks(text, config);
        }
        List<String> blocks = new ArrayList<>();
        for (String section : sections) {
            if (section.length() > targetSize) {
                appendSlicedBlocks(blocks, section, targetSize, overlap, minLength);
            } else if (section.length() >= minLength || blocks.isEmpty()) {
                blocks.add(section.trim());
            }
        }
        return toSourceChunks(blocks, null);
    }

    private static List<FrontIndexChunk> buildStructureSourceChunks(List<String> structuredBlocks, String fallbackText, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1600);
        int overlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 120);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> sections = normalizeStructuredSections(structuredBlocks);
        if (sections.size() < 2) {
            return buildStructureSourceChunks(fallbackText, config);
        }
        List<String> blocks = new ArrayList<>();
        for (String section : sections) {
            if (section.length() > targetSize) {
                appendSlicedBlocks(blocks, section, targetSize, overlap, minLength);
            } else if (section.length() >= minLength || blocks.isEmpty()) {
                blocks.add(section.trim());
            }
        }
        return toSourceChunks(blocks, null);
    }

    private static List<FrontIndexChunk> buildDelimiterSourceChunks(String text, Map<String, Object> config) {
        String delimiter = decodeDelimiter(asText(config.get("delimiter"), "\\n"));
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 1);
        if (delimiter == null || delimiter.isEmpty()) {
            delimiter = "\n";
        }
        String[] rawParts = text.split(java.util.regex.Pattern.quote(delimiter));
        List<String> blocks = new ArrayList<>();
        for (String rawPart : rawParts) {
            String block = rawPart == null ? "" : rawPart.trim();
            if (!block.isBlank() && (block.length() >= minLength || blocks.isEmpty())) {
                blocks.add(block);
            }
        }
        if (blocks.isEmpty()) {
            return buildSentenceSourceChunks(text, config);
        }
        return toSourceChunks(blocks, null);
    }

    private static List<FrontIndexChunk> buildParentChildSourceChunks(String text, Map<String, Object> config) {
        int parentSize = positiveOrDefault(asInt(config.get("parentChunkSize")), 1600);
        int parentOverlap = nonNegativeOrDefault(asInt(config.get("parentOverlap")), 180);
        int childSize = positiveOrDefault(asInt(config.get("childChunkSize")), 480);
        int childOverlap = nonNegativeOrDefault(asInt(config.get("childOverlap")), 60);
        int minLength = 120;

        List<String> parents = buildParentChildParentBlocks(text, parentSize, parentOverlap, minLength);

        List<FrontIndexChunk> chunks = new ArrayList<>();
        int orderNo = 1;
        int parentIndex = 1;
        for (String parent : parents) {
            String parentRef = "parent-" + parentIndex++;
            chunks.add(new FrontIndexChunk(parent, "parent", parentRef, orderNo++));
            List<String> children = new ArrayList<>();
            appendSlicedBlocks(children, parent, childSize, childOverlap, Math.min(minLength, childSize));
            for (String child : children) {
                chunks.add(new FrontIndexChunk(child, "child", parentRef, orderNo++));
            }
        }
        return chunks;
    }

    private static List<FrontIndexChunk> buildParentChildSourceChunks(List<String> structuredBlocks, String fallbackText, Map<String, Object> config) {
        int parentSize = positiveOrDefault(asInt(config.get("parentChunkSize")), 1600);
        int parentOverlap = nonNegativeOrDefault(asInt(config.get("parentOverlap")), 180);
        int childSize = positiveOrDefault(asInt(config.get("childChunkSize")), 480);
        int childOverlap = nonNegativeOrDefault(asInt(config.get("childOverlap")), 60);
        int minLength = 120;

        List<String> parents = buildParentChildParentBlocks(structuredBlocks, fallbackText, parentSize, parentOverlap, minLength);

        List<FrontIndexChunk> chunks = new ArrayList<>();
        int orderNo = 1;
        int parentIndex = 1;
        for (String parent : parents) {
            String parentRef = "parent-" + parentIndex++;
            chunks.add(new FrontIndexChunk(parent, "parent", parentRef, orderNo++));
            List<String> children = new ArrayList<>();
            appendSlicedBlocks(children, parent, childSize, childOverlap, Math.min(minLength, childSize));
            for (String child : children) {
                chunks.add(new FrontIndexChunk(child, "child", parentRef, orderNo++));
            }
        }
        return chunks;
    }

    private static List<FrontIndexChunk> toSourceChunks(List<String> blocks, String role) {
        List<FrontIndexChunk> chunks = new ArrayList<>();
        int orderNo = 1;
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            chunks.add(new FrontIndexChunk(block.trim(), role, null, orderNo++));
        }
        return chunks;
    }

    private static String previewTitle(String ruleType, String role, int orderNo) {
        if ("parent".equalsIgnoreCase(role)) {
            return "父片 " + orderNo;
        }
        if ("child".equalsIgnoreCase(role)) {
            return "子片 " + orderNo;
        }
        if ("summary".equalsIgnoreCase(role) || "SUMMARY".equalsIgnoreCase(ruleType)) {
            return "摘要索引 " + orderNo;
        }
        if ("hypothetical-question".equalsIgnoreCase(role) || "HYPOTHETICAL_QUESTION".equalsIgnoreCase(ruleType)) {
            return "假设问题索引 " + orderNo;
        }
        if ("metadata".equalsIgnoreCase(role) || "METADATA".equalsIgnoreCase(ruleType)) {
            return "元数据索引 " + orderNo;
        }
        return "源块 " + orderNo;
    }

    private static List<PreviewBlockDto> buildSentencePreviewBlocks(String text, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1200);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> sentences = splitSentences(text);
        if (sentences.isEmpty()) {
            return buildFixedSizePreviewBlocks(text, config, "句子分片 ");
        }

        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : sentences) {
            if (sentence.length() >= targetSize) {
                flushPreviewBuffer(blocks, current, minLength);
                appendSlicedBlocks(blocks, sentence, targetSize, 0, minLength);
                continue;
            }
            if (current.length() > 0 && current.length() + 1 + sentence.length() > targetSize) {
                flushPreviewBuffer(blocks, current, minLength);
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(sentence);
        }
        flushPreviewBuffer(blocks, current, minLength);
        return toPreviewBlocks(blocks, "句子分片 ");
    }

    private static List<PreviewBlockDto> buildFixedSizePreviewBlocks(String text, Map<String, Object> config, String titlePrefix) {
        int chunkSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1200);
        int chunkOverlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 160);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> blocks = new ArrayList<>();
        appendSlicedBlocks(blocks, text, chunkSize, chunkOverlap, minLength);
        return toPreviewBlocks(blocks, titlePrefix);
    }

    private static List<PreviewBlockDto> buildRecursivePreviewBlocks(String text, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1200);
        int overlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 160);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> paragraphs = splitParagraphs(text);
        if (paragraphs.isEmpty()) {
            return buildFixedSizePreviewBlocks(text, config, "递归分片 ");
        }

        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            if (paragraph.length() > targetSize) {
                flushRecursiveBuffer(blocks, current, targetSize, overlap, minLength);
                List<String> sentences = splitSentences(paragraph);
                if (sentences.size() > 1) {
                    blocks.addAll(extractSentenceBlocks(sentences, targetSize, minLength));
                } else {
                    appendSlicedBlocks(blocks, paragraph, targetSize, overlap, minLength);
                }
                continue;
            }
            int extra = current.length() == 0 ? paragraph.length() : paragraph.length() + 2;
            if (current.length() > 0 && current.length() + extra > targetSize) {
                flushRecursiveBuffer(blocks, current, targetSize, overlap, minLength);
            }
            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(paragraph);
        }
        flushRecursiveBuffer(blocks, current, targetSize, overlap, minLength);
        return toPreviewBlocks(blocks, "递归分片 ");
    }

    private static List<PreviewBlockDto> buildStructurePreviewBlocks(String text, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1600);
        int overlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 120);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> sections = splitStructureSections(text);
        if (sections.size() < 2) {
            return buildRecursivePreviewBlocks(text, config);
        }

        List<String> blocks = new ArrayList<>();
        for (String section : sections) {
            if (section.length() > targetSize) {
                appendSlicedBlocks(blocks, section, targetSize, overlap, minLength);
            } else if (section.length() >= minLength || blocks.isEmpty()) {
                blocks.add(section.trim());
            }
        }
        return toPreviewBlocks(blocks, "结构分片 ");
    }

    private static List<PreviewBlockDto> buildStructurePreviewBlocks(List<String> structuredBlocks, String fallbackText, Map<String, Object> config) {
        int targetSize = positiveOrDefault(asInt(config.get("sourceChunkSize")), 1600);
        int overlap = nonNegativeOrDefault(asInt(config.get("sourceChunkOverlap")), 120);
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 120);
        List<String> sections = normalizeStructuredSections(structuredBlocks);
        if (sections.size() < 2) {
            return buildStructurePreviewBlocks(fallbackText, config);
        }
        List<String> blocks = new ArrayList<>();
        for (String section : sections) {
            if (section.length() > targetSize) {
                appendSlicedBlocks(blocks, section, targetSize, overlap, minLength);
            } else if (section.length() >= minLength || blocks.isEmpty()) {
                blocks.add(section.trim());
            }
        }
        return toPreviewBlocks(blocks, "结构分片 ");
    }

    private static List<PreviewBlockDto> buildDelimiterPreviewBlocks(String text, Map<String, Object> config) {
        String delimiter = decodeDelimiter(asText(config.get("delimiter"), "\\n"));
        int minLength = positiveOrDefault(asInt(config.get("minChunkLength")), 1);
        if (delimiter == null || delimiter.isEmpty()) {
            delimiter = "\n";
        }
        String[] rawParts = text.split(java.util.regex.Pattern.quote(delimiter));
        List<String> blocks = new ArrayList<>();
        for (String rawPart : rawParts) {
            String block = rawPart == null ? "" : rawPart.trim();
            if (!block.isBlank() && (block.length() >= minLength || blocks.isEmpty())) {
                blocks.add(block);
            }
        }
        if (blocks.isEmpty()) {
            return buildSentencePreviewBlocks(text, config);
        }
        return toPreviewBlocks(blocks, "分隔符分片 ");
    }

    private static List<PreviewBlockDto> buildParentChildPreviewBlocks(String text, Map<String, Object> config) {
        int parentSize = positiveOrDefault(asInt(config.get("parentChunkSize")), 1600);
        int parentOverlap = nonNegativeOrDefault(asInt(config.get("parentOverlap")), 180);
        int childSize = positiveOrDefault(asInt(config.get("childChunkSize")), 480);
        int childOverlap = nonNegativeOrDefault(asInt(config.get("childOverlap")), 60);
        int minLength = 120;

        List<String> parents = buildParentChildParentBlocks(text, parentSize, parentOverlap, minLength);

        List<PreviewBlockDto> previews = new ArrayList<>();
        int parentNo = 1;
        int childNo = 1;
        for (String parent : parents) {
            String parentRef = "parent-" + parentNo;
            previews.add(new PreviewBlockDto("父片 " + parentNo++, parent, "parent", parentRef));
            List<String> children = new ArrayList<>();
            appendSlicedBlocks(children, parent, childSize, childOverlap, Math.min(minLength, childSize));
            for (String child : children) {
                previews.add(new PreviewBlockDto("子片 " + childNo++, child, "child", parentRef));
            }
        }
        return previews;
    }

    private static List<PreviewBlockDto> buildParentChildPreviewBlocks(List<String> structuredBlocks, String fallbackText, Map<String, Object> config) {
        int parentSize = positiveOrDefault(asInt(config.get("parentChunkSize")), 1600);
        int parentOverlap = nonNegativeOrDefault(asInt(config.get("parentOverlap")), 180);
        int childSize = positiveOrDefault(asInt(config.get("childChunkSize")), 480);
        int childOverlap = nonNegativeOrDefault(asInt(config.get("childOverlap")), 60);
        int minLength = 120;

        List<String> parents = buildParentChildParentBlocks(structuredBlocks, fallbackText, parentSize, parentOverlap, minLength);

        List<PreviewBlockDto> previews = new ArrayList<>();
        int parentNo = 1;
        int childNo = 1;
        for (String parent : parents) {
            String parentRef = "parent-" + parentNo;
            previews.add(new PreviewBlockDto("父片 " + parentNo++, parent, "parent", parentRef));
            List<String> children = new ArrayList<>();
            appendSlicedBlocks(children, parent, childSize, childOverlap, Math.min(minLength, childSize));
            for (String child : children) {
                previews.add(new PreviewBlockDto("子片 " + childNo++, child, "child", parentRef));
            }
        }
        return previews;
    }

    private static List<String> buildParentChildParentBlocks(String text, int parentSize, int parentOverlap, int minLength) {
        List<String> sections = splitStructureSections(text);
        List<String> parents = new ArrayList<>();
        if (sections.size() < 2) {
            appendSlicedBlocks(parents, text, parentSize, parentOverlap, minLength);
            return parents;
        }
        for (String section : sections) {
            if (section == null || section.isBlank()) {
                continue;
            }
            String normalized = section.trim();
            if (normalized.length() > parentSize) {
                appendSlicedBlocks(parents, normalized, parentSize, parentOverlap, minLength);
                continue;
            }
            parents.add(normalized);
        }
        if (parents.isEmpty()) {
            appendSlicedBlocks(parents, text, parentSize, parentOverlap, minLength);
        }
        return parents;
    }

    private static List<String> buildParentChildParentBlocks(List<String> structuredBlocks, String fallbackText, int parentSize, int parentOverlap, int minLength) {
        List<String> sections = normalizeStructuredSections(structuredBlocks);
        if (sections.size() < 2) {
            return buildParentChildParentBlocks(fallbackText, parentSize, parentOverlap, minLength);
        }
        List<String> parents = new ArrayList<>();
        for (String section : sections) {
            if (section == null || section.isBlank()) {
                continue;
            }
            String normalized = section.trim();
            if (normalized.length() > parentSize) {
                appendSlicedBlocks(parents, normalized, parentSize, parentOverlap, minLength);
                continue;
            }
            parents.add(normalized);
        }
        if (parents.isEmpty()) {
            appendSlicedBlocks(parents, fallbackText, parentSize, parentOverlap, minLength);
        }
        return parents;
    }

    private static List<PreviewBlockDto> toPreviewBlocks(List<String> blocks, String titlePrefix) {
        List<PreviewBlockDto> previews = new ArrayList<>();
        int orderNo = 1;
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            previews.add(new PreviewBlockDto(titlePrefix + orderNo++, block.trim()));
        }
        return previews;
    }

    private static void appendSlicedBlocks(List<String> target, String text, int chunkSize, int overlap, int minLength) {
        if (text == null || text.isBlank()) {
            return;
        }
        int actualChunkSize = Math.max(200, chunkSize);
        int actualOverlap = Math.max(0, Math.min(overlap, actualChunkSize - 1));
        int step = Math.max(1, actualChunkSize - actualOverlap);
        int index = 0;
        while (index < text.length()) {
            int end = Math.min(text.length(), index + actualChunkSize);
            String block = text.substring(index, end).trim();
            if (!block.isBlank() && (block.length() >= minLength || end >= text.length() || target.isEmpty())) {
                target.add(block);
            }
            if (end >= text.length()) {
                break;
            }
            index += step;
        }
    }

    private static void flushPreviewBuffer(List<String> blocks, StringBuilder current, int minLength) {
        if (current.length() == 0) {
            return;
        }
        String block = current.toString().trim();
        if (!block.isBlank() && (block.length() >= minLength || blocks.isEmpty())) {
            blocks.add(block);
        }
        current.setLength(0);
    }

    private static void flushRecursiveBuffer(List<String> blocks, StringBuilder current, int targetSize, int overlap, int minLength) {
        if (current.length() == 0) {
            return;
        }
        String block = current.toString().trim();
        current.setLength(0);
        if (block.isBlank()) {
            return;
        }
        if (block.length() > targetSize) {
            appendSlicedBlocks(blocks, block, targetSize, overlap, minLength);
        } else if (block.length() >= minLength || blocks.isEmpty()) {
            blocks.add(block);
        }
    }

    private static List<String> extractSentenceBlocks(List<String> sentences, int targetSize, int minLength) {
        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : sentences) {
            if (sentence.length() >= targetSize) {
                flushPreviewBuffer(blocks, current, minLength);
                appendSlicedBlocks(blocks, sentence, targetSize, 0, minLength);
                continue;
            }
            if (current.length() > 0 && current.length() + 1 + sentence.length() > targetSize) {
                flushPreviewBuffer(blocks, current, minLength);
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(sentence);
        }
        flushPreviewBuffer(blocks, current, minLength);
        return blocks;
    }

    private static List<String> splitParagraphs(String text) {
        List<String> paragraphs = new ArrayList<>();
        String[] rawParagraphs = text.split("\n\\s*\n");
        for (String raw : rawParagraphs) {
            String paragraph = raw == null ? "" : raw.trim();
            if (!paragraph.isBlank()) {
                paragraphs.add(paragraph);
            }
        }
        if (!paragraphs.isEmpty()) {
            return paragraphs;
        }
        String[] rawLines = text.split("\n+");
        for (String raw : rawLines) {
            String line = raw == null ? "" : raw.trim();
            if (!line.isBlank()) {
                paragraphs.add(line);
            }
        }
        return paragraphs;
    }

    private static List<String> splitSentences(String text) {
        List<String> sentences = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return sentences;
        }
        BreakIterator iterator = BreakIterator.getSentenceInstance(Locale.SIMPLIFIED_CHINESE);
        iterator.setText(text);
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
            String candidate = normalizeSentenceCandidate(text.substring(start, end));
            if (candidate.isBlank()) {
                continue;
            }
            if (!sentences.isEmpty() && shouldMergeSentence(sentences.get(sentences.size() - 1), candidate)) {
                int lastIndex = sentences.size() - 1;
                sentences.set(lastIndex, sentences.get(lastIndex) + "\n" + candidate);
            } else {
                sentences.add(candidate);
            }
        }
        if (sentences.isEmpty()) {
            String fallback = normalizeSentenceCandidate(text);
            if (!fallback.isBlank()) {
                sentences.add(fallback);
            }
        }
        return sentences;
    }

    private static String normalizeSentenceCandidate(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n").trim();
    }

    private static boolean shouldMergeSentence(String previous, String current) {
        if (current == null || current.isBlank()) {
            return true;
        }
        String trimmed = current.trim();
        if (trimmed.length() <= 8) {
            return true;
        }
        return trimmed.matches("^[、，；：）)]?.*")
                && !isStructureHeading(trimmed)
                && !isTableRow(trimmed)
                && previous != null
                && previous.length() < 1000;
    }

    private static List<String> splitStructureSections(String text) {
        List<String> sections = new ArrayList<>();
        String[] lines = text.split("\n");
        StringBuilder current = new StringBuilder();
        boolean inTableBlock = false;
        boolean pendingBlankLine = false;
        for (String line : lines) {
            String trimmed = line == null ? "" : line.trim();
            if (trimmed.isBlank()) {
                if (inTableBlock && current.length() > 0) {
                    sections.add(current.toString().trim());
                    current.setLength(0);
                    inTableBlock = false;
                } else if (current.length() > 0) {
                    pendingBlankLine = true;
                }
                continue;
            }

            boolean tableRow = isTableRow(trimmed);
            if (tableRow) {
                if (!inTableBlock && current.length() > 0) {
                    sections.add(current.toString().trim());
                    current.setLength(0);
                }
                if (current.length() > 0) {
                    current.append('\n');
                }
                current.append(trimmed);
                inTableBlock = true;
                pendingBlankLine = false;
                continue;
            }

            if (inTableBlock && current.length() > 0) {
                sections.add(current.toString().trim());
                current.setLength(0);
                inTableBlock = false;
            }

            if (isStructureHeading(trimmed) && current.length() > 0) {
                sections.add(current.toString().trim());
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append(pendingBlankLine ? "\n\n" : "\n");
            }
            current.append(trimmed);
            pendingBlankLine = false;
        }
        if (current.length() > 0) {
            sections.add(current.toString().trim());
        }
        return sections;
    }

    private static boolean isStructureHeading(String line) {
        return line.startsWith("#")
                || line.matches("^目录\\s*$")
                || line.matches("^第[一二三四五六七八九十百千0-9]+[章节条部分篇].*")
                || line.matches("^第[一二三四五六七八九十百千0-9]+款.*")
                || line.matches("^[0-9]+(\\.[0-9]+){0,3}\\s+.*")
                || line.matches("^[0-9]+\\.$")
                || line.matches("^[0-9]+\\.\\s*.*")
                || line.matches("^[0-9]+[、.)）].*")
                || line.matches("^[①②③④⑤⑥⑦⑧⑨⑩].*")
                || line.matches("^[一二三四五六七八九十]+[、.].*")
                || line.matches("^[（(][一二三四五六七八九十0-9]+[)）].*")
                || line.matches("^[A-Za-z][.、)]\\s*.*")
                || line.matches("^[a-zA-Z]\\.[0-9]+\\s*.*")
                || line.matches("^附件\\s*[一二三四五六七八九十百千0-9A-Za-z]*.*")
                || line.matches("^附录\\s*[一二三四五六七八九十百千0-9A-Za-z]*.*")
                || line.matches("^(表|图)\\s*[一二三四五六七八九十百千0-9]+.*")
                || line.matches("^表格\\s*[一二三四五六七八九十百千0-9A-Za-z]*.*");
    }

    private static boolean isTableRow(String line) {
        if (line == null || line.isBlank()) {
            return false;
        }
        if (line.contains("|")) {
            return true;
        }
        if (line.contains("\t")) {
            return true;
        }
        return line.matches("^\\S+(\\s{2,}\\S+){2,}$");
    }

    private static int positiveOrDefault(Integer value, int defaultValue) {
        return value != null && value > 0 ? value : defaultValue;
    }

    private static int nonNegativeOrDefault(Integer value, int defaultValue) {
        return value != null && value >= 0 ? value : defaultValue;
    }

    private static Integer asInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String decodeDelimiter(String rawValue) {
        String value = rawValue == null ? "" : rawValue;
        return value
                .replace("\\r\\n", "\r\n")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }

    private static boolean hasStructuredBlocks(List<String> structuredBlocks) {
        return structuredBlocks != null && !structuredBlocks.isEmpty();
    }

    private static List<String> normalizeStructuredSections(List<String> structuredBlocks) {
        List<String> sections = new ArrayList<>();
        if (structuredBlocks == null) {
            return sections;
        }
        for (String raw : structuredBlocks) {
            String block = normalizeStructuredBlock(raw);
            if (!block.isBlank()) {
                sections.add(block);
            }
        }
        return sections;
    }

    private static String resolveChunkingText(String fileName, String contentType, byte[] content, List<String> structuredBlocks, boolean usePdfStructuredBlocks) {
        if (hasStructuredBlocks(structuredBlocks)) {
            return joinStructuredBlocks(structuredBlocks);
        }
        return tryReadText(fileName, contentType, content, usePdfStructuredBlocks);
    }

    private static boolean shouldUsePdfStructuredBlocks(ChunkingMode chunkingMode, String fileName, String contentType) {
        return chunkingMode == ChunkingMode.PARENT_CHILD && isPdfFile(fileName, contentType);
    }

    private byte[] loadFileContent(KbDocumentFileEntity file) {
        return documentFileStorage.load(file);
    }

    private static String buildDocumentFileUrl(String documentId) {
        return documentId == null || documentId.isBlank()
                ? null
                : DOCUMENT_FILE_PATH_TEMPLATE.formatted(documentId);
    }

    private static List<String> buildSegmentBlocks(String fileName, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            return List.of();
        }

        List<String> structuredBlocks = extractStructuredBlocks(fileName, contentType, content);
        if (structuredBlocks != null && !structuredBlocks.isEmpty()) {
            return packSegmentBlocks(structuredBlocks);
        }

        String extracted = extractTextForPreview(fileName, contentType, content, 400_000);
        if (extracted == null || extracted.isBlank()) {
            return List.of();
        }

        String normalized = extracted.replace("\r\n", "\n").trim();
        if (normalized.isBlank()) {
            return List.of();
        }

        List<String> paragraphs = new ArrayList<>();
        String[] parts = normalized.split("\n\\s*\n");
        for (String p : parts) {
            String s = p.trim();
            if (!s.isBlank()) {
                paragraphs.add(s);
            }
        }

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

        return packSegmentBlocks(paragraphs);
    }

    private static List<String> packSegmentBlocks(List<String> paragraphs) {
        if (paragraphs == null || paragraphs.isEmpty()) {
            return List.of();
        }
        final int maxChars = 10_000;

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
        return tryReadText(fileName, contentType, content, true);
    }

    private static String tryReadText(String fileName, String contentType, byte[] content, boolean usePdfStructuredBlocks) {
        if (content == null || content.length == 0) {
            return null;
        }
        List<String> structuredBlocks = shouldExtractStructuredBlocks(fileName, contentType, usePdfStructuredBlocks)
                ? extractStructuredBlocks(fileName, contentType, content)
                : List.of();
        if (structuredBlocks != null && !structuredBlocks.isEmpty()) {
            return joinStructuredBlocks(structuredBlocks);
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

    private static boolean shouldExtractStructuredBlocks(String fileName, String contentType, boolean usePdfStructuredBlocks) {
        if (!usePdfStructuredBlocks && isPdfFile(fileName, contentType)) {
            return false;
        }
        return true;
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

    private static List<String> extractStructuredBlocks(String fileName, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            return List.of();
        }
        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String lowerType = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        try {
            if (lowerName.endsWith(".pdf")
                    || lowerType.contains("application/pdf")) {
                return extractPdfBlocks(content);
            }
            if (lowerName.endsWith(".docx")
                    || lowerType.contains("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) {
                return extractDocxBlocks(content);
            }
            if (lowerName.endsWith(".doc")
                    || lowerType.contains("application/msword")) {
                return extractDocBlocks(content);
            }
        } catch (Exception ex) {
            log.warn("[知识库管理] Word 结构化解析失败 fileName={} contentType={} error={}",
                    fileName, contentType, ex.getMessage());
        }
        return List.of();
    }

    private static boolean isPdfFile(String fileName, String contentType) {
        String lowerName = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String lowerType = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        return lowerName.endsWith(".pdf") || lowerType.contains("application/pdf");
    }

    private static String joinStructuredBlocks(List<String> structuredBlocks) {
        if (structuredBlocks == null || structuredBlocks.isEmpty()) {
            return "";
        }
        StringBuilder joined = new StringBuilder();
        for (String rawBlock : structuredBlocks) {
            String block = normalizeStructuredBlock(rawBlock);
            if (block.isBlank()) {
                continue;
            }
            if (joined.length() > 0) {
                joined.append("\n\n");
            }
            joined.append(block);
        }
        return joined.toString().trim();
    }

    private static List<String> extractPdfBlocks(byte[] content) throws Exception {
        List<String> mineruBlocks = extractPdfBlocksWithMineru(content);
        if (!mineruBlocks.isEmpty()) {
            return mineruBlocks;
        }
        try (PDDocument document = PDDocument.load(content)) {
            LayoutAwarePdfStripper stripper = new LayoutAwarePdfStripper();
            stripper.getText(document);
            List<String> blocks = buildPdfSemanticBlocks(stripper.lines());
            if (!blocks.isEmpty()) {
                return cleanupPdfBlocks(blocks);
            }

            String extracted = cleanDocText(stripper.getRawText());
            if (extracted.isBlank()) {
                return List.of();
            }
            List<String> fallbackBlocks = splitParagraphs(extracted);
            return cleanupPdfBlocks(buildSemanticBlocks(fallbackBlocks));
        }
    }

    private static List<String> extractPdfBlocksWithMineru(byte[] content) {
        String executable = resolveMineruExecutable();
        if (executable == null || executable.isBlank()) {
            return List.of();
        }
        Path tempPdf = null;
        try {
            tempPdf = Files.createTempFile("kb-mineru-", ".pdf");
            Files.write(tempPdf, content);

            ProcessBuilder processBuilder = new ProcessBuilder(executable, "flash-extract", tempPdf.toAbsolutePath().toString());
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();
            String output;
            try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
                output = reader.lines().reduce("", (left, right) -> left.isEmpty() ? right : left + "\n" + right);
            }
            boolean finished = process.waitFor(MINERU_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("[知识库管理] MinerU PDF 结构化超时 timeoutSeconds={}", MINERU_TIMEOUT_SECONDS);
                return List.of();
            }
            if (process.exitValue() != 0) {
                log.warn("[知识库管理] MinerU PDF 结构化失败 exitCode={} output={}", process.exitValue(), trim(output, 500));
                return List.of();
            }
            return parseMineruMarkdownToBlocks(output);
        } catch (Exception ex) {
            log.warn("[知识库管理] MinerU PDF 结构化异常 error={}", ex.getMessage());
            return List.of();
        } finally {
            if (tempPdf != null) {
                try {
                    Files.deleteIfExists(tempPdf);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String resolveMineruExecutable() {
        String configured = System.getenv(MINERU_EXECUTABLE_ENV);
        if (configured != null && !configured.isBlank() && Files.exists(Path.of(configured))) {
            return configured;
        }
        if (Files.exists(Path.of(DEFAULT_MINERU_EXECUTABLE))) {
            return DEFAULT_MINERU_EXECUTABLE;
        }
        return null;
    }

    private static List<String> parseMineruMarkdownToBlocks(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return List.of();
        }
        List<String> blocks = new ArrayList<>();
        MarkdownSectionBuilder current = new MarkdownSectionBuilder();
        try (BufferedReader reader = new BufferedReader(new StringReader(markdown))) {
            boolean previousBlank = false;
            String rawLine;
            while ((rawLine = reader.readLine()) != null) {
                String line = rawLine == null ? "" : rawLine.trim();
                if (shouldSkipMineruMarkdownLine(line)) {
                    continue;
                }
                if (line.isBlank()) {
                    previousBlank = true;
                    continue;
                }

                if (isMarkdownHeadingLine(line)) {
                    flushMarkdownSection(blocks, current);
                    current.startHeading(stripMarkdownHeading(line));
                    previousBlank = false;
                    continue;
                }

                String normalizedLine = normalizeMineruMarkdownLine(line);
                if (normalizedLine.isBlank()) {
                    previousBlank = true;
                    continue;
                }
                current.appendContent(normalizedLine, previousBlank, isMarkdownTableLine(line));
                previousBlank = false;
            }
        } catch (IOException ex) {
            log.warn("[知识库管理] MinerU Markdown 结构化解析失败 error={}", ex.getMessage());
            return List.of();
        }
        flushMarkdownSection(blocks, current);
        return cleanupPdfBlocks(blocks);
    }

    private static boolean isMarkdownHeadingLine(String line) {
        return line != null && line.matches("^#{1,6}\\s+.*$");
    }

    private static String stripMarkdownHeading(String line) {
        if (line == null || line.isBlank()) {
            return "";
        }
        return normalizeMineruMarkdownLine(line.replaceFirst("^#{1,6}\\s+", ""));
    }

    private static boolean isMarkdownTableLine(String line) {
        if (line == null || line.isBlank()) {
            return false;
        }
        String trimmed = line.trim();
        return trimmed.contains("|") && !trimmed.matches("^\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?$");
    }

    private static boolean shouldSkipMineruMarkdownLine(String line) {
        if (line == null) {
            return true;
        }
        String trimmed = line.trim();
        return trimmed.startsWith("![")
                || trimmed.matches("^Thinking\\.\\.\\..*")
                || "Done".equalsIgnoreCase(trimmed);
    }

    private static void flushMarkdownSection(List<String> blocks, MarkdownSectionBuilder section) {
        if (section == null || section.isBlank()) {
            return;
        }
        blocks.add(section.build());
        section.clear();
    }

    private static String normalizeMineruMarkdownLine(String line) {
        if (line == null || line.isBlank()) {
            return "";
        }
        String normalized = cleanDocText(line)
                .replaceAll("^#{1,6}\\s*", "")
                .replaceAll("([甲乙丙丁])\\s+方", "$1方")
                .replaceAll("身\\s*份\\s*证\\s*号\\s*码", "身份证号码")
                .replaceAll("联\\s*系\\s*电\\s*话", "联系电话")
                .replaceAll("\\s*：\\s*", "：")
                .replaceAll("\\s{2,}", " ")
                .trim();
        normalized = normalized.replaceAll("(?<=[\\p{IsHan}])\\s+(?=[\\p{IsHan}])", "");
        normalized = normalized.replaceAll("(?<=[\\p{IsHan}])\\s+(?=[0-9A-Za-z])", " ");
        normalized = normalized.replaceAll("(?<=[0-9A-Za-z])\\s+(?=[\\p{IsHan}])", " ");
        return normalized.trim();
    }

    private static List<String> buildPdfSemanticBlocks(List<PdfLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        List<PdfLine> normalizedLines = normalizePdfLines(lines);
        float bodyFontSize = estimatePdfBodyFontSize(normalizedLines);
        float normalLineGap = estimatePdfLineGap(normalizedLines);
        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean currentIsTable = false;
        PdfLine previous = null;

        for (PdfLine line : normalizedLines) {
            String text = cleanPdfLineText(line.text());
            if (text.isBlank()) {
                continue;
            }
            boolean tableLine = isTableRow(text);
            boolean headingLine = isPdfHeadingLine(line, text, bodyFontSize);
            if (current.length() == 0) {
                current.append(text);
                currentIsTable = tableLine;
                previous = new PdfLine(line.pageNo(), line.startX(), line.topY(), line.endX(), line.fontSize(), text);
                continue;
            }

            if (headingLine || tableLine != currentIsTable) {
                flushSemanticBlock(blocks, current);
                current.append(text);
                currentIsTable = tableLine;
                previous = new PdfLine(line.pageNo(), line.startX(), line.topY(), line.endX(), line.fontSize(), text);
                continue;
            }

            current.append(resolvePdfLineSeparator(previous, line, text, normalLineGap));
            current.append(text);
            previous = new PdfLine(line.pageNo(), line.startX(), line.topY(), line.endX(), line.fontSize(), text);
        }
        flushSemanticBlock(blocks, current);
        return blocks;
    }

    private static List<PdfLine> normalizePdfLines(List<PdfLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        List<PdfLine> filteredLines = dropPdfNoiseLines(lines);
        float normalLineGap = estimatePdfLineGap(filteredLines);
        List<PdfLine> normalized = new ArrayList<>();
        int index = 0;
        while (index < filteredLines.size()) {
            PdfLine current = filteredLines.get(index);
            String currentText = cleanPdfLineText(current.text());
            if (currentText.isBlank()) {
                index++;
                continue;
            }
            if (!isShortStackedFragment(currentText) || !isNarrowPdfLine(current)) {
                normalized.add(new PdfLine(current.pageNo(), current.startX(), current.topY(), current.endX(), current.fontSize(), currentText));
                index++;
                continue;
            }

            StringBuilder merged = new StringBuilder(currentText);
            float endX = current.endX();
            float fontSize = current.fontSize();
            int nextIndex = index + 1;
            PdfLine previous = current;
            while (nextIndex < filteredLines.size()) {
                PdfLine next = filteredLines.get(nextIndex);
                String nextText = cleanPdfLineText(next.text());
                if (nextText.isBlank()
                        || next.pageNo() != current.pageNo()
                        || !isShortStackedFragment(nextText)
                        || !isNarrowPdfLine(next)
                        || Math.abs(next.startX() - current.startX()) > 10f) {
                    break;
                }
                float lineGap = Math.abs(next.topY() - previous.topY());
                float allowedGap = normalLineGap > 0 ? normalLineGap * 1.35f : 18f;
                if (lineGap > Math.max(allowedGap, 18f)) {
                    break;
                }
                merged.append(nextText);
                endX = Math.max(endX, next.endX());
                fontSize = Math.max(fontSize, next.fontSize());
                previous = next;
                nextIndex++;
            }

            normalized.add(new PdfLine(current.pageNo(), current.startX(), current.topY(), endX, fontSize, merged.toString()));
            index = nextIndex;
        }
        return normalized;
    }

    private static List<PdfLine> dropPdfNoiseLines(List<PdfLine> lines) {
        List<PdfLine> filtered = new ArrayList<>();
        for (PdfLine line : lines) {
            String text = cleanPdfLineText(line.text());
            if (text.isBlank() || isPdfNoiseLine(text)) {
                continue;
            }
            filtered.add(new PdfLine(line.pageNo(), line.startX(), line.topY(), line.endX(), line.fontSize(), text));
        }
        return filtered;
    }

    private static String resolvePdfLineSeparator(PdfLine previous, PdfLine current, String currentText, float normalLineGap) {
        if (previous == null) {
            return "";
        }
        if (previous.pageNo() != current.pageNo()) {
            return shouldMergeAcrossPages(previous.text(), currentText) ? "" : "\n\n";
        }

        float lineGap = Math.abs(current.topY() - previous.topY());
        boolean gapBreak = normalLineGap > 0 && lineGap > normalLineGap * 1.65f;
        boolean indentBreak = Math.abs(current.startX() - previous.startX()) > 14f
                && previous.text().matches(".*[。！？!?；;：:]$");
        boolean inlineFragment = isLikelyInlineFragment(previous.text(), currentText);
        boolean continuation = isLikelyContinuationLine(previous.text(), currentText);
        if (inlineFragment || continuation) {
            return "";
        }
        if (gapBreak || indentBreak) {
            return "\n\n";
        }
        return "";
    }

    private static boolean shouldMergeAcrossPages(String previousText, String currentText) {
        if (previousText == null || previousText.isBlank() || currentText == null || currentText.isBlank()) {
            return false;
        }
        String previous = previousText.trim();
        String current = currentText.trim();
        if (startsWithStructureHeading(current) || isTableRow(current)) {
            return false;
        }
        if (previous.matches(".*[。！？!?；;：:]$")) {
            return false;
        }
        return !current.matches("^[第（一二三四五六七八九十0-9A-Za-z①②③④⑤⑥⑦⑧⑨⑩].*");
    }

    private static boolean isLikelyContinuationLine(String previousText, String currentText) {
        if (previousText == null || previousText.isBlank() || currentText == null || currentText.isBlank()) {
            return false;
        }
        String previous = previousText.trim();
        String current = currentText.trim();
        if (startsWithStructureHeading(current) || isTableRow(current)) {
            return false;
        }
        if (!previous.matches(".*[。！？!?；;：:]$")) {
            return true;
        }
        return current.matches("^[，,、；;：:）)].*");
    }

    private static boolean isLikelyInlineFragment(String previousText, String currentText) {
        if (previousText == null || previousText.isBlank() || currentText == null || currentText.isBlank()) {
            return false;
        }
        String previous = previousText.trim();
        String current = currentText.trim();
        if (startsWithStructureHeading(current) || isTableRow(current)) {
            return false;
        }
        if (previous.length() <= 2 || current.length() <= 2) {
            return true;
        }
        if (!previous.matches(".*[。！？!?；;：:]$")) {
            return true;
        }
        return false;
    }

    private static boolean isPdfHeadingLine(PdfLine line, String text, float bodyFontSize) {
        if (startsWithStructureHeading(text)) {
            return true;
        }
        if (bodyFontSize <= 0) {
            return false;
        }
        if (line.fontSize() >= bodyFontSize * 1.18f && text.length() <= 60) {
            return true;
        }
        return line.startX() < 80f && text.length() <= 40 && text.matches("^[\\p{IsHan}A-Za-z0-9（）()、.\\-\\s]+$");
    }

    private static float estimatePdfBodyFontSize(List<PdfLine> lines) {
        List<Float> sizes = new ArrayList<>();
        for (PdfLine line : lines) {
            if (line != null && line.fontSize() > 0) {
                sizes.add(line.fontSize());
            }
        }
        if (sizes.isEmpty()) {
            return 0f;
        }
        Collections.sort(sizes);
        return sizes.get(sizes.size() / 2);
    }

    private static float estimatePdfLineGap(List<PdfLine> lines) {
        List<Float> gaps = new ArrayList<>();
        PdfLine previous = null;
        for (PdfLine line : lines) {
            if (previous != null && previous.pageNo() == line.pageNo()) {
                float gap = Math.abs(line.topY() - previous.topY());
                if (gap > 1f && gap < 80f) {
                    gaps.add(gap);
                }
            }
            previous = line;
        }
        if (gaps.isEmpty()) {
            return 0f;
        }
        Collections.sort(gaps);
        return gaps.get(gaps.size() / 2);
    }

    private static String cleanPdfLineText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u0000', ' ')
                .replace('\u00A0', ' ')
                .replace("\r", "\n")
                .replaceAll("[\\t ]{3,}", "  ")
                .trim();
    }

    private static boolean isShortStackedFragment(String text) {
        if (text == null) {
            return false;
        }
        String normalized = text.trim();
        if (normalized.isBlank() || normalized.length() > 3) {
            return false;
        }
        if (normalized.matches("^[甲乙丙丁戊己庚辛壬癸方页共号码证身份第材料邮寄地址合同期限试用期]{1,3}$")) {
            return true;
        }
        return normalized.matches("^[0-9A-Za-z一二三四五六七八九十①②③④⑤⑥⑦⑧⑨⑩（）()：:./-]{1,3}$");
    }

    private static boolean isNarrowPdfLine(PdfLine line) {
        if (line == null) {
            return false;
        }
        return line.endX() - line.startX() <= 48f;
    }

    private static boolean isPdfNoiseLine(String text) {
        if (text == null) {
            return false;
        }
        String normalized = text.replace(" ", "").trim();
        return normalized.matches("^第\\d+页共\\d+页$")
                || normalized.matches("^第\\d+页$")
                || normalized.matches("^共\\d+页$")
                || normalized.matches("^Page\\d+$");
    }

    private static List<String> cleanupPdfBlocks(List<String> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String raw : blocks) {
            String block = cleanDocText(raw)
                    .replaceAll("([甲乙丙丁])\\s*方", "$1方")
                    .replaceAll("身\\s*份\\s*证\\s*号\\s*码", "身份证号码")
                    .replaceAll("(身份证号)\\s*(码)", "$1$2")
                    .replaceAll("第\\s*(\\d+)\\s*页\\s*共\\s*(\\d+)\\s*页", "第$1页共$2页")
                    .replaceAll("([（(])\\s+", "$1")
                    .replaceAll("\\s+([）)])", "$1")
                    .replaceAll("\\s*第\\d+页共\\d+页\\s*", "")
                    .replaceAll("\\n{2,}", "\n")
                    .trim();
            if (block.isBlank()) {
                continue;
            }
            if (block.matches("^第\\d+页共\\d+页$") || block.matches("^第\\d+页$") || block.matches("^共\\d+页$")) {
                continue;
            }
            cleaned.add(block);
        }
        return cleaned;
    }

    private static List<String> extractDocBlocks(byte[] content) throws Exception {
        List<String> blocks = new ArrayList<>();
        try (HWPFDocument document = new HWPFDocument(new ByteArrayInputStream(content))) {
            Range range = document.getRange();
            TableIterator tableIterator = new TableIterator(range);
            int paragraphIndex = 0;
            while (paragraphIndex < range.numParagraphs()) {
                Paragraph paragraph = range.getParagraph(paragraphIndex);
                if (paragraph.isInTable() && tableIterator.hasNext()) {
                    Table table = tableIterator.next();
                    String tableText = cleanDocText(table.text());
                    if (!tableText.isBlank()) {
                        blocks.add(tableText);
                    }
                    paragraphIndex = findNextParagraphIndex(range, table.getEndOffset(), paragraphIndex + 1);
                    continue;
                }
                String text = cleanDocText(paragraph.text());
                if (!text.isBlank()) {
                    blocks.add(text);
                }
                paragraphIndex++;
            }
        }
        return buildSemanticBlocks(blocks);
    }

    private static int findNextParagraphIndex(Range range, int endOffset, int fallback) {
        for (int i = Math.max(0, fallback); i < range.numParagraphs(); i++) {
            if (range.getParagraph(i).getStartOffset() >= endOffset) {
                return i;
            }
        }
        return Math.max(fallback, range.numParagraphs());
    }

    private static List<String> extractDocxBlocks(byte[] content) throws Exception {
        List<String> blocks = new ArrayList<>();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content))) {
            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String text = cleanDocText(paragraph.getText());
                    if (!text.isBlank()) {
                        blocks.add(text);
                    }
                } else if (element instanceof XWPFTable table) {
                    String tableText = extractDocxTableText(table);
                    if (!tableText.isBlank()) {
                        blocks.add(tableText);
                    }
                }
            }
        }
        return buildSemanticBlocks(blocks);
    }

    private static List<String> buildSemanticBlocks(List<String> physicalBlocks) {
        if (physicalBlocks == null || physicalBlocks.isEmpty()) {
            return List.of();
        }
        List<String> semanticBlocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean currentIsTable = false;
        String previousTail = null;

        for (String rawBlock : physicalBlocks) {
            String block = cleanDocText(rawBlock);
            if (block.isBlank()) {
                continue;
            }

            boolean tableBlock = isTableBlock(block);
            boolean structureStart = startsWithStructureHeading(block);
            if (current.length() == 0) {
                current.append(block);
                currentIsTable = tableBlock;
                previousTail = lastNonBlankLine(block);
                continue;
            }

            if (tableBlock || currentIsTable || structureStart) {
                flushSemanticBlock(semanticBlocks, current);
                current.append(block);
                currentIsTable = tableBlock;
            } else {
                current.append(shouldKeepPhysicalBreak(previousTail, block) ? "\n\n" : "\n");
                current.append(block);
            }
            previousTail = lastNonBlankLine(block);
        }
        flushSemanticBlock(semanticBlocks, current);
        return semanticBlocks;
    }

    private static void flushSemanticBlock(List<String> target, StringBuilder current) {
        if (current.length() == 0) {
            return;
        }
        String block = current.toString().trim();
        current.setLength(0);
        if (!block.isBlank()) {
            target.add(block);
        }
    }

    private static boolean shouldKeepPhysicalBreak(String previousTail, String currentBlock) {
        if (previousTail == null || previousTail.isBlank() || currentBlock == null || currentBlock.isBlank()) {
            return true;
        }
        String previous = previousTail.trim();
        String current = firstNonBlankLine(currentBlock);
        if (current.isBlank()) {
            return true;
        }
        if (current.matches("^[，,。；;：:、）)].*")) {
            return false;
        }
        if (!previous.matches(".*[。！？!?；;：:]$")) {
            return false;
        }
        return true;
    }

    private static boolean startsWithStructureHeading(String block) {
        return isStructureHeading(firstNonBlankLine(block));
    }

    private static boolean isTableBlock(String block) {
        if (block == null || block.isBlank()) {
            return false;
        }
        String[] lines = block.split("\n");
        int tableRows = 0;
        for (String line : lines) {
            if (isTableRow(line == null ? "" : line.trim())) {
                tableRows++;
            }
        }
        return tableRows > 0;
    }

    private static String firstNonBlankLine(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        for (String line : text.split("\n")) {
            String trimmed = line == null ? "" : line.trim();
            if (!trimmed.isBlank()) {
                return trimmed;
            }
        }
        return "";
    }

    private static String lastNonBlankLine(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String[] lines = text.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String trimmed = lines[i] == null ? "" : lines[i].trim();
            if (!trimmed.isBlank()) {
                return trimmed;
            }
        }
        return "";
    }

    private static String extractDocxTableText(XWPFTable table) {
        List<String> lines = new ArrayList<>();
        for (XWPFTableRow row : table.getRows()) {
            List<String> cells = new ArrayList<>();
            for (XWPFTableCell cell : row.getTableCells()) {
                cells.add(cleanDocText(cell.getText()));
            }
            String joined = String.join("\t", cells).trim();
            if (!joined.isBlank()) {
                lines.add(joined);
            }
        }
        return String.join("\n", lines).trim();
    }

    private static String cleanDocText(String raw) {
        return normalizeStructuredBlock(raw);
    }

    private static String normalizeStructuredBlock(String raw) {
        if (raw == null) {
            return "";
        }
        String normalized = raw
                .replace('\u0000', ' ')
                .replace('\u0007', ' ')
                .replace('\u000b', '\n')
                .replace('\u00A0', ' ')
                .replace("\r\n", "\n")
                .replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        StringBuilder cleaned = new StringBuilder();
        int blankLines = 0;
        for (String line : lines) {
            String cleanedLine = cleanStructuredLine(line);
            if (cleanedLine.isBlank()) {
                blankLines++;
                continue;
            }
            if (cleaned.length() > 0) {
                cleaned.append('\n');
            }
            cleaned.append(cleanedLine);
            blankLines = 0;
        }
        return cleaned.toString().trim();
    }

    private static String cleanStructuredLine(String raw) {
        if (raw == null) {
            return "";
        }
        int end = raw.length();
        while (end > 0 && Character.isWhitespace(raw.charAt(end - 1))) {
            end--;
        }
        StringBuilder cleaned = new StringBuilder(end);
        for (int i = 0; i < end; i++) {
            char ch = raw.charAt(i);
            if (Character.isISOControl(ch) && ch != '\t') {
                continue;
            }
            cleaned.append(ch);
        }
        return cleaned.toString();
    }

    private record PdfLine(int pageNo, float startX, float topY, float endX, float fontSize, String text) {
    }

    private static final class MarkdownSectionBuilder {
        private final StringBuilder text = new StringBuilder();

        private void startHeading(String heading) {
            clear();
            appendLine(heading);
        }

        private void appendContent(String content, boolean previousBlank, boolean tableLine) {
            if (content == null || content.isBlank()) {
                return;
            }
            if (text.length() == 0) {
                appendLine(content);
                return;
            }
            if (tableLine) {
                text.append('\n');
            } else if (previousBlank) {
                text.append("\n\n");
            } else {
                text.append('\n');
            }
            appendLine(content);
        }

        private void appendLine(String line) {
            if (line != null && !line.isBlank()) {
                text.append(line.trim());
            }
        }

        private boolean isBlank() {
            return text.toString().trim().isBlank();
        }

        private String build() {
            return text.toString().trim();
        }

        private void clear() {
            text.setLength(0);
        }
    }

    private static final class LayoutAwarePdfStripper extends PDFTextStripper {
        private final List<PdfLine> lines = new ArrayList<>();
        private final StringBuilder rawText = new StringBuilder();

        private LayoutAwarePdfStripper() throws IOException {
            super();
            setSortByPosition(true);
            setLineSeparator("\n");
            setSuppressDuplicateOverlappingText(true);
        }

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
            super.writeString(text, textPositions);
            String normalized = cleanPdfLineText(text);
            if (normalized.isBlank() || textPositions == null || textPositions.isEmpty()) {
                return;
            }
            float startX = Float.MAX_VALUE;
            float endX = 0f;
            float topY = Float.MAX_VALUE;
            float fontSize = 0f;
            for (TextPosition position : textPositions) {
                startX = Math.min(startX, position.getXDirAdj());
                endX = Math.max(endX, position.getXDirAdj() + position.getWidthDirAdj());
                topY = Math.min(topY, position.getYDirAdj());
                fontSize = Math.max(fontSize, position.getFontSizeInPt());
            }
            lines.add(new PdfLine(getCurrentPageNo(), startX, topY, endX, fontSize, normalized));
            if (rawText.length() > 0) {
                rawText.append('\n');
            }
            rawText.append(normalized);
        }

        private List<PdfLine> lines() {
            return lines;
        }

        private String getRawText() {
            return rawText.toString();
        }
    }

}
