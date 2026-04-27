package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.sn.platform.ai.internal.dto.index.DeleteIndexResponse;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexResponse;
import org.sn.platform.ai.internal.service.index.PublishIndexChunkStrategy;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

/**
 * 向量索引服务：把“文档分片 chunks”写入向量库（Milvus）。
 * <p>
 * 设计原则：
 * - ai-agent-service 只做“索引/检索”能力，不在这里做复杂的文档解析（那是 system-server/indexer 的职责）
 * - Metadata 里带上 documentId/directoryId/knowledgeBaseId 等字段，方便后续过滤与溯源展示
 */
@Service
public class VectorIndexService {

    public static final String META_KB_ID = "knowledgeBaseId";
    public static final String META_DIRECTORY_ID = "directoryId";
    public static final String META_DOCUMENT_ID = "documentId";
    public static final String META_SOURCE_NAME = "sourceName";
    public static final String META_PAGE_NO = "pageNo";
    public static final String META_CHUNK_ID = "chunkId";
    public static final String META_PUBLISH_VERSION = "publishVersion";
    public static final String META_CHUNK_RULE_TYPE = "chunkRuleType";
    public static final String META_CHUNK_ROLE = "chunkRole";
    public static final String META_PARENT_CHUNK_ID = "parentChunkId";
    public static final String META_CHUNK_ORDER = "chunkOrder";
    public static final String META_SOURCE_CHUNK_ID = "sourceChunkId";

    private final Optional<VectorStore> vectorStore;
    private final List<PublishIndexChunkStrategy> chunkStrategies;

    public VectorIndexService(Optional<VectorStore> vectorStore, List<PublishIndexChunkStrategy> chunkStrategies) {
        this.vectorStore = vectorStore;
        this.chunkStrategies = chunkStrategies;
    }

    public PublishTaskIndexResponse indexPublishTask(PublishTaskIndexRequest request) {
        if (vectorStore.isEmpty()) {
            return new PublishTaskIndexResponse(0, "SKIPPED(vectorstore disabled)");
        }

        List<IndexChunkDto> effectiveChunks = resolveChunks(request);
        List<Document> docs = new ArrayList<>();
        for (IndexChunkDto chunk : effectiveChunks) {
            Map<String, Object> metadata = new HashMap<>();
            putIfNotBlank(metadata, META_KB_ID, request.knowledgeBaseId());
            putIfNotBlank(metadata, META_DIRECTORY_ID, request.directoryId());
            putIfNotBlank(metadata, META_DOCUMENT_ID, request.documentId());
            putIfNotBlank(metadata, META_SOURCE_NAME, request.documentName());
            putIfNotBlank(metadata, META_PUBLISH_VERSION, request.publishVersion());
            putIfNotBlank(metadata, META_CHUNK_ID, chunk.chunkId());
            putIfNotBlank(metadata, META_CHUNK_RULE_TYPE, request.chunkRuleType());
            putIfNotBlank(metadata, META_CHUNK_ROLE, chunk.chunkRole());
            putIfNotBlank(metadata, META_PARENT_CHUNK_ID, chunk.parentChunkId());
            if (chunk.pageNo() != null) {
                metadata.put(META_PAGE_NO, chunk.pageNo());
            }
            if (chunk.chunkOrder() != null) {
                metadata.put(META_CHUNK_ORDER, chunk.chunkOrder());
            }
            if (chunk.metadata() != null && !chunk.metadata().isEmpty()) {
                metadata.putAll(chunk.metadata());
            }

            // 使用 chunkId 作为 Document.id，便于后续按 id 删除/重建索引。
            docs.add(new Document(chunk.chunkId(), chunk.chunkText(), metadata));
        }

        vectorStore.get().add(docs);
        return new PublishTaskIndexResponse(docs.size(), "OK");
    }

    public DeleteIndexResponse deleteByDocumentId(String documentId) {
        if (vectorStore.isEmpty()) {
            return new DeleteIndexResponse(0, "SKIPPED(vectorstore disabled)");
        }
        String docId = documentId == null ? "" : documentId.trim();
        if (docId.isBlank()) {
            throw new IllegalStateException("documentId is required");
        }
        FilterExpressionBuilder builder = new FilterExpressionBuilder();
        vectorStore.get().delete(builder.eq(META_DOCUMENT_ID, docId).build());
        return new DeleteIndexResponse(0, "OK");
    }

    private List<IndexChunkDto> resolveChunks(PublishTaskIndexRequest request) {
        for (PublishIndexChunkStrategy strategy : chunkStrategies) {
            if (strategy.supports(request.chunkRuleType())) {
                List<IndexChunkDto> chunks = strategy.buildChunks(request);
                if (!chunks.isEmpty()) {
                    return chunks;
                }
            }
        }
        return request.chunks() == null ? List.of() : request.chunks();
    }

    private static void putIfNotBlank(Map<String, Object> map, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        map.put(key, value);
    }
}
