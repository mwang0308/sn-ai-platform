package org.sn.demo.agent.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import org.sn.demo.agent.model.AgentDecision;
import org.sn.demo.agent.model.AgentDecisionPayload;
import org.sn.demo.agent.model.Observation;
import org.sn.demo.agent.model.ToolCall;
import org.sn.demo.agent.support.AgentLog;
import org.sn.demo.agent.tool.ToolCollection;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;

/**
 * 带工具调用能力的 ReAct Agent。
 *
 * 这一层把 ReAct 的两个抽象方法落地：
 * think：调用大模型，让模型按 JSON 协议给出决策。
 * act：根据模型返回的 toolName/toolInput 调用本地工具。
 */
public abstract class OpenManusToolCallAgent extends OpenManusReActAgent {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    protected final ChatClient chatClient;
    protected final ToolCollection tools;

    protected OpenManusToolCallAgent(String name, ChatClient chatClient, ToolCollection tools, int maxSteps) {
        super(name, maxSteps);
        this.chatClient = chatClient;
        this.tools = tools;
    }

    @Override
    protected AgentDecision think(String task) {
        // 把任务、可用工具、历史观察一起发给模型，让模型决定下一步。
        String systemPrompt = systemPrompt();
        String decisionPrompt = buildDecisionPrompt(task);
        AgentLog.info("准备调用大模型进行 ReAct 决策，本轮 system 提示词：\n" + systemPrompt);
        AgentLog.info("准备调用大模型进行 ReAct 决策，本轮 user 提示词：\n" + decisionPrompt);

        String rawReply = chatClient.prompt()
                .system(systemPrompt)
                .user(decisionPrompt)
                .options(ChatOptions.builder().build())
                .call()
                .content();

        String replyText = rawReply == null ? "" : rawReply.trim();
        AgentLog.info("大模型 ReAct 决策原始返回：\n" + replyText);
        return parseDecision(replyText);
    }

    @Override
    protected Observation act(AgentDecision decision) {
        // 模型只负责“选工具和填参数”，真正执行工具的是 Java 代码。
        return tools.execute(new ToolCall(decision.toolName(), decision.toolInput()));
    }

    /**
     * 这是本 demo 最重要的提示词之一：要求模型严格按 JSON 返回决策。
     */
    protected String buildDecisionPrompt(String task) {
        return """
                用户目标:
                %s

                当前是第 %d / %d 步。

                可用工具:
                %s

                历史 scratchpad:
                %s

                请严格只返回一个 JSON 对象，不要输出 markdown，不要输出额外解释。
                JSON 协议如下:
                {
                  "decision": "ACT" 或 "FINISH",
                  "thought": "你当前的简短推理",
                  "toolName": "工具名；当 decision=ACT 时必填",
                  "toolInput": {"key":"value"},
                  "finalAnswer": "当 decision=FINISH 时必填"
                }
                要求:
                1. 一次只允许一个 Action。
                2. 如果需要外部信息或模板，返回 ACT。
                3. 如果 Observation 已经足够回答，返回 FINISH。
                4. toolInput 里只放当前工具需要的字段。
                """.formatted(task, currentStep, maxSteps, tools.describe(), scratchpad());
    }

    protected String systemPrompt() {
        return """
                你是一个采用 OpenManus 风格 ReAct 模式的中文智能体。
                工作流是 Decision -> Action -> Observation -> Agent Loop。
                你必须先判断下一步是否需要行动；需要行动时只能选一个工具；拿到观察后再继续下一轮。
                你必须严格返回 JSON 对象。
                """;
    }

    private AgentDecision parseDecision(String rawReply) {
        // 大模型有时会在 JSON 外面多输出文字，所以先尝试截取 JSON 部分。
        String json = extractJson(rawReply);
        try {
            AgentDecisionPayload payload = MAPPER.readValue(json, AgentDecisionPayload.class);
            return new AgentDecision(
                    payload.decision,
                    payload.thought,
                    payload.toolName,
                    payload.toolInput == null ? new LinkedHashMap<>() : payload.toolInput,
                    payload.finalAnswer);
        } catch (Exception e) {
            // 解析失败时不要让程序崩掉，返回一个 FINISH 决策，并把原始输出交给用户排查。
            return new AgentDecision(
                    "FINISH",
                    "模型输出未严格遵循 JSON 协议，直接降级结束。",
                    "",
                    new LinkedHashMap<>(),
                    "模型输出解析失败，原始内容如下：\n" + rawReply);
        }
    }

    private String extractJson(String rawReply) {
        if (rawReply == null) {
            return "{}";
        }
        String trimmed = rawReply.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return trimmed;
        }
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return trimmed.substring(start, end + 1);
        }
        return "{}";
    }
}
