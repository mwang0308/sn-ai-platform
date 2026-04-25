package org.sn.platform.system.kb.controller;

import org.sn.platform.system.kb.dto.ChunkPreviewRequest;
import org.sn.platform.system.kb.dto.ChunkPreviewResponse;
import org.sn.platform.system.kb.dto.CreateDirectoryRequest;
import org.sn.platform.system.kb.dto.DirectoryDto;
import org.sn.platform.system.kb.dto.DocumentPublishRequest;
import org.sn.platform.system.kb.dto.DocumentPublishResponse;
import org.sn.platform.system.kb.dto.PublishTaskDto;
import org.sn.platform.system.kb.dto.UpdateDirectoryRequest;
import org.sn.platform.system.kb.dto.DocumentSaveRequest;
import org.sn.platform.system.kb.dto.DocumentSaveResponse;
import org.sn.platform.system.kb.dto.DocumentUploadRequest;
import org.sn.platform.system.kb.dto.DocumentUploadResponse;
import org.sn.platform.system.kb.dto.HotwordDto;
import org.sn.platform.system.kb.dto.HotwordRecordRequest;
import org.sn.platform.system.kb.dto.HotwordRecordResponse;
import org.sn.platform.system.kb.dto.RetrievalStrategyDto;
import org.sn.platform.system.kb.dto.SaveRetrievalStrategyRequest;
import org.sn.platform.system.kb.service.KnowledgeAdminService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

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
}
