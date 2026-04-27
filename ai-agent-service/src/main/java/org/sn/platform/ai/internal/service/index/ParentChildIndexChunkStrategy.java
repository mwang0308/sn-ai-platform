package org.sn.platform.ai.internal.service.index;

import org.sn.platform.common.kb.FrontIndexRuleType;
import org.springframework.stereotype.Component;

@Component
public class ParentChildIndexChunkStrategy extends AbstractFrontIndexStrategy {

    public ParentChildIndexChunkStrategy(FrontIndexGenerationSupport generationSupport) {
        super(FrontIndexRuleType.PARENT_CHILD, generationSupport);
    }

    @Override
    public java.util.List<org.sn.platform.ai.internal.dto.index.IndexChunkDto> buildChunks(org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest request) {
        return childChunks(request).stream()
                .map(chunk -> derivedChunk(chunk, "", chunk.chunkText(), "child", chunk.chunkOrder(), java.util.Map.of()))
                .toList();
    }
}
