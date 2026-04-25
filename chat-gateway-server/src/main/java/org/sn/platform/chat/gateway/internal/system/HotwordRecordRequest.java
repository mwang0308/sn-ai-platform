package org.sn.platform.chat.gateway.internal.system;

import jakarta.validation.constraints.NotBlank;

/**
 * 热词记录请求：MVP 先做“记录 + 查询”。
 */
public record HotwordRecordRequest(
        /** 原始问题文本。 */
        @NotBlank String question,
        /** 目录 ID：可用于统计归因（MVP 可为空）。 */
        String directoryId
) {
}
