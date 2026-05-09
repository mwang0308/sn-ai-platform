package org.sn.platform.system.kb.controller;

import org.sn.platform.system.kb.dto.ChunkPreviewRequest;
import org.sn.platform.system.kb.dto.ChunkPreviewResponse;
import org.sn.platform.system.kb.dto.ChunkTextQueryRequest;
import org.sn.platform.system.kb.dto.CreateDirectoryRequest;
import org.sn.platform.system.kb.dto.DirectoryDto;
import org.sn.platform.system.kb.dto.DocumentPublishRequest;
import org.sn.platform.system.kb.dto.DocumentPublishResponse;
import org.sn.platform.system.kb.dto.PublishTaskDto;
import org.sn.platform.system.kb.dto.PublishTaskStatusUpdateRequest;
import org.sn.platform.system.kb.dto.UpdateDirectoryRequest;
import org.sn.platform.system.kb.dto.DocumentSaveRequest;
import org.sn.platform.system.kb.dto.DocumentSaveResponse;
import org.sn.platform.system.kb.dto.DocumentDto;
import org.sn.platform.system.kb.dto.DocumentFilePayload;
import org.sn.platform.system.kb.dto.DocumentSegmentDto;
import org.sn.platform.system.kb.dto.DocumentUploadRequest;
import org.sn.platform.system.kb.dto.DocumentUploadResponse;
import org.sn.platform.system.kb.dto.HotwordDto;
import org.sn.platform.system.kb.dto.HotwordRecordRequest;
import org.sn.platform.system.kb.dto.HotwordRecordResponse;
import org.sn.platform.system.kb.dto.LatestSavedDocumentDto;
import org.sn.platform.system.kb.dto.RetrievalStrategyDto;
import org.sn.platform.system.kb.dto.SaveRetrievalStrategyRequest;
import org.sn.platform.system.kb.service.KnowledgeAdminService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/kb")
public class KnowledgeAdminController {

    private final KnowledgeAdminService knowledgeAdminService;

    public KnowledgeAdminController(KnowledgeAdminService knowledgeAdminService) {
        this.knowledgeAdminService = knowledgeAdminService;
    }

    @GetMapping("/directories")
    public List<DirectoryDto> listDirectories() {
        return knowledgeAdminService.listDirectories();
    }

    @GetMapping("/directories/{directoryId}")
    public DirectoryDto getDirectory(@PathVariable String directoryId) {
        return knowledgeAdminService.getDirectory(directoryId);
    }

    @PostMapping("/directories")
    @ResponseStatus(HttpStatus.CREATED)
    public DirectoryDto createDirectory(@Valid @RequestBody CreateDirectoryRequest request) {
        return knowledgeAdminService.createDirectory(request);
    }

    @PutMapping("/directories/{directoryId}")
    public DirectoryDto updateDirectory(
            @PathVariable String directoryId,
            @Valid @RequestBody UpdateDirectoryRequest request
    ) {
        return knowledgeAdminService.updateDirectory(directoryId, request);
    }

    @DeleteMapping("/directories/{directoryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDirectory(@PathVariable String directoryId) {
        knowledgeAdminService.deleteDirectory(directoryId);
    }

    @GetMapping("/hotwords")
    public List<HotwordDto> listHotwords() {
        return knowledgeAdminService.listHotwords();
    }

    @PostMapping("/hotwords/record")
    public HotwordRecordResponse recordHotword(@Valid @RequestBody HotwordRecordRequest request) {
        return knowledgeAdminService.recordHotword(request);
    }

    @GetMapping("/retrieval-strategies")
    public List<RetrievalStrategyDto> listRetrievalStrategies() {
        return knowledgeAdminService.listRetrievalStrategies();
    }

    @PostMapping("/retrieval-strategies")
    @ResponseStatus(HttpStatus.CREATED)
    public RetrievalStrategyDto createRetrievalStrategy(@Valid @RequestBody SaveRetrievalStrategyRequest request) {
        return knowledgeAdminService.createRetrievalStrategy(request);
    }

    @PutMapping("/retrieval-strategies/{strategyCode}")
    public RetrievalStrategyDto updateRetrievalStrategy(
            @PathVariable String strategyCode,
            @Valid @RequestBody SaveRetrievalStrategyRequest request
    ) {
        return knowledgeAdminService.updateRetrievalStrategy(strategyCode, request);
    }

    @DeleteMapping("/retrieval-strategies/{strategyCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRetrievalStrategy(@PathVariable String strategyCode) {
        knowledgeAdminService.deleteRetrievalStrategy(strategyCode);
    }

    @GetMapping("/publish-tasks")
    public List<PublishTaskDto> listPublishTasks() {
        return knowledgeAdminService.listPublishTasks();
    }

    @PostMapping("/documents/upload-preview")
    public DocumentUploadResponse uploadPreview(@Valid @RequestBody DocumentUploadRequest request) {
        return knowledgeAdminService.buildUploadPreview(request);
    }

    @PostMapping(value = "/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentUploadResponse uploadDocument(
            @RequestParam("directoryId") String directoryId,
            @RequestParam("file") MultipartFile file
    ) {
        return knowledgeAdminService.uploadDocument(directoryId, file);
    }

    @PostMapping(value = "/documents/commit-upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentUploadResponse commitUploadDocument(
            @RequestParam("directoryId") String directoryId,
            @RequestParam("file") MultipartFile file
    ) {
        return knowledgeAdminService.commitUploadDocument(directoryId, file);
    }

    @GetMapping("/directories/{directoryId}/documents/latest")
    public LatestSavedDocumentDto latestSavedDocument(@PathVariable String directoryId) {
        return knowledgeAdminService.getLatestSavedDocument(directoryId);
    }

    @GetMapping("/directories/{directoryId}/documents")
    public List<DocumentDto> listDocuments(@PathVariable String directoryId) {
        return knowledgeAdminService.listDocuments(directoryId);
    }

    @GetMapping("/documents/{documentId}")
    public DocumentDto getDocument(@PathVariable String documentId) {
        return knowledgeAdminService.getDocument(documentId);
    }

    @GetMapping("/documents/{documentId}/file")
    public ResponseEntity<byte[]> getDocumentFile(@PathVariable String documentId) {
        DocumentFilePayload payload = knowledgeAdminService.loadDocumentFile(documentId);
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (payload.contentType() != null && !payload.contentType().isBlank()) {
            mediaType = MediaType.parseMediaType(payload.contentType());
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(payload.fileName()).build().toString()
                )
                .body(payload.content());
    }

    @DeleteMapping("/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable String documentId) {
        knowledgeAdminService.deleteDocument(documentId);
    }

    @GetMapping("/documents/{documentId}/segments")
    public List<DocumentSegmentDto> listDocumentSegments(@PathVariable String documentId) {
        return knowledgeAdminService.listDocumentSegments(documentId);
    }

    @GetMapping("/documents/{documentId}/chunks")
    public List<org.sn.platform.system.kb.dto.PreviewBlockDto> listDocumentChunks(@PathVariable String documentId) {
        return knowledgeAdminService.listDocumentChunks(documentId);
    }

    @PostMapping("/internal/chunks/texts")
    public Map<String, String> loadChunkTexts(@Valid @RequestBody ChunkTextQueryRequest request) {
        return knowledgeAdminService.loadChunkTexts(request);
    }

    @PostMapping("/documents/chunk-preview")
    public ChunkPreviewResponse chunkPreview(@Valid @RequestBody ChunkPreviewRequest request) {
        return knowledgeAdminService.buildChunkPreview(request);
    }

    @PostMapping("/documents/save")
    public DocumentSaveResponse saveDocument(@Valid @RequestBody DocumentSaveRequest request) {
        return knowledgeAdminService.saveDocument(request);
    }

    @PostMapping("/documents/publish")
    public DocumentPublishResponse publishDocument(@Valid @RequestBody DocumentPublishRequest request) {
        return knowledgeAdminService.publishDocument(request);
    }

    @PostMapping("/internal/publish-tasks/status")
    public void updatePublishTaskStatus(@Valid @RequestBody PublishTaskStatusUpdateRequest request) {
        knowledgeAdminService.updatePublishTaskStatus(request);
    }
}
