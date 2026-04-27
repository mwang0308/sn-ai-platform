package org.sn.platform.ai.internal.service.index;

import java.util.List;
import org.sn.platform.ai.internal.dto.index.IndexChunkDto;
import org.sn.platform.ai.internal.dto.index.PublishTaskIndexRequest;

public interface PublishIndexChunkStrategy {

    boolean supports(String chunkRuleType);

    List<IndexChunkDto> buildChunks(PublishTaskIndexRequest request);
}
