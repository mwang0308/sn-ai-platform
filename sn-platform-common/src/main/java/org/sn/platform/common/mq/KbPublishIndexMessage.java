package org.sn.platform.common.mq;

import java.util.List;
import java.util.Map;

public record KbPublishIndexMessage(
        String taskId,
        String knowledgeBaseId,
        String directoryId,
        String documentId,
        String documentName,
        String publishVersion,
        String chunkRuleType,
        Map<String, Integer> chunkConfig,
        List<KbDocumentSegmentMessage> segments,
        List<KbIndexChunkMessage> chunks
) {
}
