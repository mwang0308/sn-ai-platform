package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record DocumentPublishRequest(
        @NotBlank String documentId,
        @NotBlank String directoryId,
        @NotNull ChunkRuleType ruleType,
        Map<String, Integer> config
) {
}
