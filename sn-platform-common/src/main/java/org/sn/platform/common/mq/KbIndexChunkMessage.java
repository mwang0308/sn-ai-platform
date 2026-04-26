package org.sn.platform.common.mq;

public record KbIndexChunkMessage(
        String chunkId,
        String chunkText,
        Integer pageNo
) {
}
