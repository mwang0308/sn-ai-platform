package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record DocumentSaveRequest(
        @NotBlank String documentId,
        @NotBlank String directoryId,
        @NotBlank String fileName,
        @NotNull ChunkRuleType ruleType,
        Map<String, Integer> config
) {
}
