package org.sn.platform.ai.internal.service;

import org.sn.platform.ai.internal.dto.exec.AgentExecuteRequest;
import org.sn.platform.ai.internal.dto.exec.AgentExecuteResponse;
import org.springframework.stereotype.Service;

/**
 * 多 Agent 编排统一入口。
 * <p>
 * 具体执行流由 UserChatGraphService 的 LangGraph4J 顶层图承载；保留该门面是为了
 * 让 Controller/Feign 契约稳定，后续可以按 Agent 需求继续演进图节点。
 */
@Service
public class AgentOrchestratorService {

    /*
     * 这个类现在只是“入口门面”：
     * Controller 仍然注入 AgentOrchestratorService，接口路径和返回结构都不变；
     * 真正的多 Agent 流程已经放到 UserChatGraphService 的 LangGraph4J 图里。
     *
     * 这样做的好处是：外部调用方无感知，后面你要改图、加节点、换 Agent，
     * 都不需要改 chat-gateway-server 或前端。
     */
    private final UserChatGraphService userChatGraphService;

    public AgentOrchestratorService(UserChatGraphService userChatGraphService) {
        this.userChatGraphService = userChatGraphService;
    }

    public AgentExecuteResponse execute(AgentExecuteRequest request) {
        // 所有用户聊天请求统一从这里进入顶层图。
        return userChatGraphService.execute(request);
    }
}
