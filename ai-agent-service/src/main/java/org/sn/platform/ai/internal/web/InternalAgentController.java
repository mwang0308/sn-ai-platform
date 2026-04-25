package org.sn.platform.ai.internal.web;

import jakarta.validation.Valid;
import org.sn.platform.ai.internal.dto.ChatInput;
import org.sn.platform.ai.internal.dto.RouteResult;
import org.sn.platform.ai.internal.service.RouterAgentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/agent")
public class InternalAgentController {

    private final RouterAgentService routerAgentService;

    public InternalAgentController(RouterAgentService routerAgentService) {
        this.routerAgentService = routerAgentService;
    }

    @PostMapping("/route")
    public RouteResult route(@Valid @RequestBody ChatInput input) {
        return routerAgentService.route(input);
    }
}

