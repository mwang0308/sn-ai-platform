package org.sn.platform.system.kb.dto;

import java.time.Instant;
import java.util.Map;

public record DocumentDto(
        String documentId,
        String directoryId,
        String fileName,
        String fileFetchUrl,
        String status,
        String chunkRuleType,
        Map<String, Integer> chunkConfig,
        Instant createdAt,
        Instant updatedAt
) {
}
