package org.sn.platform.system.kb.dto;

import java.time.Instant;

public record DocumentDto(
        String documentId,
        String directoryId,
        String fileName,
        String status,
        String chunkRuleType,
        Integer chunkTokenSize,
        Integer chunkTokenOverlap,
        Integer chunkMinChunk,
        Instant createdAt,
        Instant updatedAt
) {
}
