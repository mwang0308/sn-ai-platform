package org.sn.platform.ai.internal.service.index;

import java.util.List;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.sn.platform.common.kb.FrontIndexRuleType;
import org.springframework.stereotype.Component;

@Component
public class ParentChildIndexChunkStrategy extends AbstractFrontIndexStrategy {

    public ParentChildIndexChunkStrategy(FrontIndexGenerationSupport generationSupport) {
        super(FrontIndexRuleType.PARENT_CHILD, generationSupport);
    }

    @Override
    public List<IndexChunkDto> buildChunks(PublishTaskIndexRequest request) {
        return childChunks(request).stream()
                .map(chunk -> derivedChunk(chunk, "", chunk.chunkText(), "child", chunk.chunkOrder(), null))
                .toList();
    }
}
