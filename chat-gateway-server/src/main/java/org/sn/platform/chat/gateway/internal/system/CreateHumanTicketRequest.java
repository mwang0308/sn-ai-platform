package org.sn.platform.chat.gateway.internal.system;

import jakarta.validation.constraints.NotBlank;

/**
 * 创建人工工单请求（转人工）。
 */
public record CreateHumanTicketRequest(
        /** 会话 ID：用于把工单与会话绑定。 */
        @NotBlank String conversationId,
        /** 用户 ID。 */
        @NotBlank String userId,
        /** 用户提问/诉求。 */
        @NotBlank String question
) {
}
