package org.sn.platform.system.kb.dto;

import java.util.List;
import java.util.Map;

public record ChunkPreviewResponse(
        String documentId,
        ChunkRuleType ruleType,
        Map<String, Integer> config,
        List<PreviewBlockDto> previews,
        int totalChunks
) {
}
