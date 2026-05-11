package org.sn.demo.agent.manus;

import org.sn.demo.agent.core.OpenManusToolCallAgent;
import org.sn.demo.agent.tool.ToolCollection;
import org.springframework.ai.chat.client.ChatClient;

/**
 * 具体的 Manus 智能体。
 *
 * Base/ReAct/ToolCall 三层负责通用机制，这个类负责定义“这个智能体是谁”。
 */
public final class OpenManusManusAgent extends OpenManusToolCallAgent {

    public OpenManusManusAgent(String name, ChatClient chatClient, ToolCollection tools, int maxSteps) {
        super(name, chatClient, tools, maxSteps);
    }

    @Override
    protected String systemPrompt() {
        return """
                你是 JavaManus，一个简化版 OpenManus 风格智能体。
                你通过 ReAct 循环解决任务：先做 Decision，再做 Action，然后读取 Observation。
                当已有信息足够完成用户目标时，必须返回 FINISH 和 finalAnswer。
                输出必须是严格 JSON。
                """;
    }
}
