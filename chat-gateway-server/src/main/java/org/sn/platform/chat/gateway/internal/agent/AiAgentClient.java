package org.sn.platform.chat.gateway.internal.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class AiAgentClient {

    private static final Logger log = LoggerFactory.getLogger(AiAgentClient.class);

    private final AiAgentFeignClient feignClient;

    public AiAgentClient(AiAgentFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    public AgentExecuteResponse execute(AgentExecuteRequest request) {
        log.info("[AiAgentClient] 调用 ai-agent-service execute conversationId={} userId={} knowledgeBaseId={} forceHuman={} content={}",
                request.input() == null ? null : request.input().conversationId(),
                request.input() == null ? null : request.input().userId(),
                request.input() == null ? null : request.input().knowledgeBaseId(),
                request.input() != null && request.input().forceHuman(),
                trim(request.input() == null ? null : request.input().content(), 200));
        AgentExecuteResponse response = feignClient.execute(request);
        log.info("[AiAgentClient] ai-agent-service execute 返回 runId={} intent={} nextAction={} confidence={} needHuman={}",
                response.runId(), response.intent(), response.nextAction(), response.confidence(), response.needHuman());
        return response;
    }

    public RouteResult route(ChatInput input) {
        return feignClient.route(input);
    }

    public RagAnswerResponse ragAnswer(RagAnswerRequest request) {
        return feignClient.ragAnswer(request);
    }

    private static String trim(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen) + "...";
    }
}
