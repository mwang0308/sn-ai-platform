package org.sn.platform.ai.internal.web;

import jakarta.validation.Valid;
import org.sn.platform.ai.internal.dto.react.ReactAgentExecuteRequest;
import org.sn.platform.ai.internal.dto.react.ReactAgentExecuteResponse;
import org.sn.platform.ai.internal.service.SpringAiReactMcpAgentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/react-agent")
public class InternalReactAgentController {

    private final SpringAiReactMcpAgentService reactAgentService;

    public InternalReactAgentController(SpringAiReactMcpAgentService reactAgentService) {
        this.reactAgentService = reactAgentService;

    }

    @PostMapping("/execute")
    public ReactAgentExecuteResponse execute(@Valid @RequestBody ReactAgentExecuteRequest request) {
        return reactAgentService.execute(request);
    }
}
