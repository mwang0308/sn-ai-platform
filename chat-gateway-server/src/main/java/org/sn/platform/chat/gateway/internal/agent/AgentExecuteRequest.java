package org.sn.platform.chat.gateway.internal.agent;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * 多 Agent 编排执行请求（网关侧 DTO）。
 */
public record AgentExecuteRequest(
        /** 统一聊天输入模型。 */
        @Valid @NotNull ChatInput input
) {
}
