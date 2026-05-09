package org.sn.platform.system.kb.service;

import org.sn.platform.system.kb.dto.ChunkPreviewRequest;
import org.sn.platform.system.kb.dto.ChunkPreviewResponse;
import org.sn.platform.system.kb.dto.ChunkTextQueryRequest;
import org.sn.platform.system.kb.dto.CreateDirectoryRequest;
import org.sn.platform.system.kb.dto.DirectoryDto;
import org.sn.platform.system.kb.dto.DocumentPublishRequest;
import org.sn.platform.system.kb.dto.DocumentPublishResponse;
import org.sn.platform.system.kb.dto.DocumentSaveRequest;
import org.sn.platform.system.kb.dto.DocumentSaveResponse;
import org.sn.platform.system.kb.dto.DocumentDto;
import org.sn.platform.system.kb.dto.DocumentFilePayload;
import org.sn.platform.system.kb.dto.DocumentSegmentDto;
import org.sn.platform.system.kb.dto.PreviewBlockDto;
import org.sn.platform.system.kb.dto.DocumentUploadRequest;
import org.sn.platform.system.kb.dto.DocumentUploadResponse;
import org.sn.platform.system.kb.dto.HotwordDto;
import org.sn.platform.system.kb.dto.HotwordRecordRequest;
import org.sn.platform.system.kb.dto.HotwordRecordResponse;
import org.sn.platform.system.kb.dto.LatestSavedDocumentDto;
import org.sn.platform.system.kb.dto.PublishTaskDto;
import org.sn.platform.system.kb.dto.PublishTaskStatusUpdateRequest;
import org.sn.platform.system.kb.dto.RetrievalStrategyDto;
import org.sn.platform.system.kb.dto.SaveRetrievalStrategyRequest;
import org.sn.platform.system.kb.dto.UpdateDirectoryRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;

public interface KnowledgeAdminService {

    List<DirectoryDto> listDirectories();

    DirectoryDto getDirectory(String directoryId);

    DirectoryDto createDirectory(CreateDirectoryRequest request);

    DirectoryDto updateDirectory(String directoryId, UpdateDirectoryRequest request);

    void deleteDirectory(String directoryId);

    List<HotwordDto> listHotwords();

    HotwordRecordResponse recordHotword(HotwordRecordRequest request);

    List<RetrievalStrategyDto> listRetrievalStrategies();

    RetrievalStrategyDto createRetrievalStrategy(SaveRetrievalStrategyRequest request);

    RetrievalStrategyDto updateRetrievalStrategy(String strategyCode, SaveRetrievalStrategyRequest request);

    void deleteRetrievalStrategy(String strategyCode);

    List<PublishTaskDto> listPublishTasks();

    DocumentUploadResponse buildUploadPreview(DocumentUploadRequest request);

    DocumentUploadResponse uploadDocument(String directoryId, MultipartFile file);

    DocumentUploadResponse commitUploadDocument(String directoryId, MultipartFile file);

    LatestSavedDocumentDto getLatestSavedDocument(String directoryId);

    List<DocumentDto> listDocuments(String directoryId);

    DocumentDto getDocument(String documentId);

    DocumentFilePayload loadDocumentFile(String documentId);

    void deleteDocument(String documentId);

    List<DocumentSegmentDto> listDocumentSegments(String documentId);

    List<PreviewBlockDto> listDocumentChunks(String documentId);

    Map<String, String> loadChunkTexts(ChunkTextQueryRequest request);

    ChunkPreviewResponse buildChunkPreview(ChunkPreviewRequest request);

    DocumentSaveResponse saveDocument(DocumentSaveRequest request);

    DocumentPublishResponse publishDocument(DocumentPublishRequest request);

    void updatePublishTaskStatus(PublishTaskStatusUpdateRequest request);
}
