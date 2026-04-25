package org.sn.platform.chat.gateway.internal.system;

import jakarta.validation.constraints.NotBlank;

/**
 * 人工工单动作请求：顾问接单/结单时提交顾问姓名。
 */
public record HumanTicketActionRequest(
        /** 顾问姓名。 */
        @NotBlank String advisorName
) {
}

