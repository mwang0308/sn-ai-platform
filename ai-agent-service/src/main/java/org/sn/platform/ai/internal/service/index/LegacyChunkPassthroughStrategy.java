package org.sn.platform.ai.internal.service.index;

import java.util.List;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;
import org.springframework.stereotype.Component;

@Component
public class LegacyChunkPassthroughStrategy implements PublishIndexChunkStrategy {

    @Override
    public boolean supports(String chunkRuleType) {
        return chunkRuleType == null
                || chunkRuleType.isBlank()
                || "FIXED".equalsIgnoreCase(chunkRuleType)
                || "SENTENCE".equalsIgnoreCase(chunkRuleType);
    }

    @Override
    public List<IndexChunkDto> buildChunks(PublishTaskIndexRequest request) {
        return request.chunks() == null ? List.of() : request.chunks();
    }
}
