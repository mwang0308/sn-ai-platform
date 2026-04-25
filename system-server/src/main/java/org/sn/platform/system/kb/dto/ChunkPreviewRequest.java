package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record ChunkPreviewRequest(
        @NotBlank String documentId,
        @NotNull ChunkRuleType ruleType,
        Map<String, Integer> config
) {
}
