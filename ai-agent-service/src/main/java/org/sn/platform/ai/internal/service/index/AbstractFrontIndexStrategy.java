package org.sn.platform.ai.internal.service.index;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.common.kb.FrontIndexRuleType;

abstract class AbstractFrontIndexStrategy implements PublishIndexChunkStrategy {

    private static final String META_SOURCE_CHUNK_ID = "sourceChunkId";

    protected final FrontIndexGenerationSupport generationSupport;
    private final FrontIndexRuleType ruleType;

    protected AbstractFrontIndexStrategy(FrontIndexRuleType ruleType, FrontIndexGenerationSupport generationSupport) {
        this.ruleType = ruleType;
        this.generationSupport = generationSupport;
    }

    @Override
    public boolean supports(String chunkRuleType) {
        return ruleType.name().equalsIgnoreCase(chunkRuleType);
    }

    protected static Map<String, Integer> safeConfig(Map<String, Integer> config) {
        return config == null ? Map.of() : config;
    }

    protected static int positive(Map<String, Integer> config, String key, int defaultValue) {
        Integer value = safeConfig(config).get(key);
        return value == null || value <= 0 ? defaultValue : value;
    }

    protected List<IndexChunkDto> sourceChunks(PublishTaskIndexRequest request) {
        if (request.chunks() == null || request.chunks().isEmpty()) {
            return List.of();
        }
        return request.chunks().stream()
                .filter(chunk -> chunk.chunkText() != null && !chunk.chunkText().isBlank())
                .filter(chunk -> !"parent".equalsIgnoreCase(chunk.chunkRole()) && !"child".equalsIgnoreCase(chunk.chunkRole()))
                .toList();
    }

    protected List<IndexChunkDto> childChunks(PublishTaskIndexRequest request) {
        if (request.chunks() == null || request.chunks().isEmpty()) {
            return List.of();
        }
        return request.chunks().stream()
                .filter(chunk -> chunk.chunkText() != null && !chunk.chunkText().isBlank())
                .filter(chunk -> "child".equalsIgnoreCase(chunk.chunkRole()))
                .toList();
    }

    protected IndexChunkDto derivedChunk(IndexChunkDto source, String suffix, String text, String role, Integer orderNo, Map<String, Object> extraMetadata) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        if (source.metadata() != null && !source.metadata().isEmpty()) {
            metadata.putAll(source.metadata());
        }
        metadata.put(META_SOURCE_CHUNK_ID, source.chunkId());
        if (extraMetadata != null && !extraMetadata.isEmpty()) {
            metadata.putAll(extraMetadata);
        }
        return new IndexChunkDto(
                source.chunkId() + suffix,
                text,
                source.pageNo(),
                role,
                source.parentChunkId(),
                orderNo == null ? source.chunkOrder() : orderNo,
                metadata
        );
    }
}
