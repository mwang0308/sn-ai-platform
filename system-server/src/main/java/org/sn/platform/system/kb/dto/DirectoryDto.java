package org.sn.platform.system.kb.dto;

public record DirectoryDto(
        String id,
        String name,
        int documentCount,
        String description
) {
}
