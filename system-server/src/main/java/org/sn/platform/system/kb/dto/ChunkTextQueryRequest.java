package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record ChunkTextQueryRequest(
        @NotEmpty List<String> chunkIds
) {
}
