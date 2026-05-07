package org.sn.platform.system.kb.dto;

public record DocumentFilePayload(
        String fileName,
        String contentType,
        byte[] content
) {
}
