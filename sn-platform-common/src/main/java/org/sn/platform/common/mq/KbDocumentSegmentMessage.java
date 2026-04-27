package org.sn.platform.common.mq;

public record KbDocumentSegmentMessage(
        Integer segNo,
        String content
) {
}
