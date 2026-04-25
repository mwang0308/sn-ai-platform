package org.sn.platform.system.kb.dto;

import java.util.List;

public record HotwordRecordResponse(
        String question,
        List<String> extractedKeywords
) {
}
