package org.sn.platform.chat.gateway.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 顾问对工单的操作请求（网关侧 REST 接口）。
 * <p>
 * 由网关代理调用 system-server 的 accept/close，并同步更新网关会话状态与通知前端。
 */
public record HumanTicketActionRequest(
        /** 顾问姓名。 */
        @NotBlank String advisorName
) {
}

