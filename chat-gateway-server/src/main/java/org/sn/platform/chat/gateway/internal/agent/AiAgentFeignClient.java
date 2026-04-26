package org.sn.platform.chat.gateway.internal.agent;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(
        name = "ai-agent-service",
        contextId = "aiAgentFeignClient",
        url = "${sn.agent.base-url}"
)
public interface AiAgentFeignClient {

    @PostMapping("/internal/agent/execute")
    AgentExecuteResponse execute(@RequestBody AgentExecuteRequest request);

    @PostMapping("/internal/agent/route")
    RouteResult route(@RequestBody ChatInput input);

    @PostMapping("/internal/rag/answer")
    RagAnswerResponse ragAnswer(@RequestBody RagAnswerRequest request);
}

