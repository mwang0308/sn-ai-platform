package org.sn.platform.system.kb.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 发布任务状态回写请求。
 *
 * @param taskId 发布任务ID
 * @param documentId 文档ID
 * @param status 发布结果状态，支持 SUCCESS / FAILED
 * @param message 状态补充说明
 */
public record PublishTaskStatusUpdateRequest(
        @NotBlank String taskId,
        @NotBlank String documentId,
        @NotBlank String status,
        String message
) {
}
