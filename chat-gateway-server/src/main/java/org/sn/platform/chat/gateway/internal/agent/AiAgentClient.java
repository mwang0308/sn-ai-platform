package org.sn.platform.chat.gateway.internal.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class AiAgentClient {

    private final RestClient restClient;

    public AiAgentClient(@Value("${sn.agent.base-url}") String baseUrl, RestClient.Builder builder) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public AgentExecuteResponse execute(AgentExecuteRequest request) {
        return restClient.post()
                .uri("/internal/agent/execute")
                .body(request)
                .retrieve()
                .body(AgentExecuteResponse.class);
    }

    public RouteResult route(ChatInput input) {
        return restClient.post()
                .uri("/internal/agent/route")
                .body(input)
                .retrieve()
                .body(RouteResult.class);
    }

    public RagAnswerResponse ragAnswer(RagAnswerRequest request) {
        return restClient.post()
                .uri("/internal/rag/answer")
                .body(request)
                .retrieve()
                .body(RagAnswerResponse.class);
    }
}
