package org.sn.platform.ai.internal.dto.exec;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import org.sn.platform.ai.internal.dto.ChatInput;

/**
 * Agent 执行请求：网关把用户输入发送给 ai-agent-service，由后者统一编排多 Agent。
 */
public record AgentExecuteRequest(
        /** 统一聊天输入模型。 */
        @Valid @NotNull ChatInput input
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
