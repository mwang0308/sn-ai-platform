package org.sn.platform.chat.gateway.internal.agent;

import org.springframework.stereotype.Component;

@Component
public class AiAgentClient {

    private final AiAgentFeignClient feignClient;

    public AiAgentClient(AiAgentFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    public AgentExecuteResponse execute(AgentExecuteRequest request) {
        return feignClient.execute(request);
    }

    public RouteResult route(ChatInput input) {
        return feignClient.route(input);
    }

    public RagAnswerResponse ragAnswer(RagAnswerRequest request) {
        return feignClient.ragAnswer(request);
    }
}
