package org.sn.platform.common.mq;

import java.util.List;

public record KbPublishIndexMessage(
        String knowledgeBaseId,
        String directoryId,
        String documentId,
        String documentName,
        String publishVersion,
        List<KbIndexChunkMessage> chunks
) {
}
