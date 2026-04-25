package org.sn.platform.ai.internal.web;

import jakarta.validation.Valid;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;
import org.sn.platform.ai.internal.service.AgentOrchestratorService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多 Agent 编排统一入口：
 * <p>
 * chat-gateway-server 推荐只调用这个接口，避免自己在网关里拼装多段调用逻辑。
 */
@RestController
@RequestMapping("/internal/agent")
public class InternalAgentExecuteController {

    private final AgentOrchestratorService agentOrchestratorService;

    public InternalAgentExecuteController(AgentOrchestratorService agentOrchestratorService) {
        this.agentOrchestratorService = agentOrchestratorService;
    }

    @PostMapping("/execute")
    public AgentExecuteResponse execute(@Valid @RequestBody AgentExecuteRequest request) {
        return agentOrchestratorService.execute(request);
    }
}

