package org.sn.platform.ai.internal.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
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

    private final Optional<VectorStore> vectorStore;

    public VectorIndexService(Optional<VectorStore> vectorStore) {
        this.vectorStore = vectorStore;
    }

    public PublishTaskIndexResponse indexPublishTask(PublishTaskIndexRequest request) {
        if (vectorStore.isEmpty()) {
            return new PublishTaskIndexResponse(0, "SKIPPED(vectorstore disabled)");
        }

        List<Document> docs = new ArrayList<>();
        for (IndexChunkDto chunk : request.chunks()) {
            Map<String, Object> metadata = new HashMap<>();
            putIfNotBlank(metadata, META_KB_ID, request.knowledgeBaseId());
            putIfNotBlank(metadata, META_DIRECTORY_ID, request.directoryId());
            putIfNotBlank(metadata, META_DOCUMENT_ID, request.documentId());
            putIfNotBlank(metadata, META_SOURCE_NAME, request.documentName());
            putIfNotBlank(metadata, META_PUBLISH_VERSION, request.publishVersion());
            putIfNotBlank(metadata, META_CHUNK_ID, chunk.chunkId());
            if (chunk.pageNo() != null) {
                metadata.put(META_PAGE_NO, chunk.pageNo());
            }

            // 使用 chunkId 作为 Document.id，便于后续按 id 删除/重建索引。
            docs.add(new Document(chunk.chunkId(), chunk.chunkText(), metadata));
        }

        vectorStore.get().add(docs);
        return new PublishTaskIndexResponse(docs.size(), "OK");
    }

    private static void putIfNotBlank(Map<String, Object> map, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        map.put(key, value);
    }
}

