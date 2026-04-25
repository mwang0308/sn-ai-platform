package org.sn.platform.ai.internal.web;

import java.util.List;
import org.sn.platform.ai.internal.service.AgentRunSnapshot;
import org.sn.platform.ai.internal.service.AgentRunStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/agent/runs")
public class InternalAgentRunController {

    private final AgentRunStore agentRunStore;

    public InternalAgentRunController(AgentRunStore agentRunStore) {
        this.agentRunStore = agentRunStore;
    }

    @GetMapping
    public List<AgentRunSnapshot> latest(@RequestParam(defaultValue = "20") int limit) {
        return agentRunStore.latest(limit);
    }

    @GetMapping("/{runId}")
    public AgentRunSnapshot get(@PathVariable String runId) {
        return agentRunStore.get(runId).orElseThrow(() -> new IllegalArgumentException("run not found: " + runId));
    }
}

