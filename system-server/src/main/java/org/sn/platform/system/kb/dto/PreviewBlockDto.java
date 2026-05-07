package org.sn.platform.system.kb.dto;

public record PreviewBlockDto(
        String title,
        String content,
        String role,
        String parentRef
) {
    public PreviewBlockDto(String title, String content) {
        this(title, content, null, null);
    }
}
