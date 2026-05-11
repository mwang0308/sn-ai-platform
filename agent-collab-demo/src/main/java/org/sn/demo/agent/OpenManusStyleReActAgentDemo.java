package org.sn.demo.agent;

import io.modelcontextprotocol.client.McpSyncClient;
import java.util.List;
import java.util.Properties;
import org.sn.demo.agent.config.DemoSpringAiApp;
import org.sn.demo.agent.config.OllamaSpringAiProperties;
import org.sn.demo.agent.manus.OpenManusManusAgent;
import org.sn.demo.agent.support.AgentLog;
import org.sn.demo.agent.support.DemoProperties;
import org.sn.demo.agent.support.ProviderMode;
import org.sn.demo.agent.tool.McpToolCollection;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Java 版 OpenManus 风格 ReAct demo 入口。
 *
 * 继承链在 core/manus 包中：
 * OpenManusBaseAgent -> OpenManusReActAgent -> OpenManusToolCallAgent -> OpenManusManusAgent
 *
 * 这个 main 方法不要求命令行参数，默认读取 src/main/resources/toy.properties。
 */
public final class OpenManusStyleReActAgentDemo {

    private static final String DEFAULT_OLLAMA_BASE_URL = "http://192.168.0.104:11434/v1";
    private static final String DEFAULT_OLLAMA_MODEL = "gpt-oss:20b-32k";

    private OpenManusStyleReActAgentDemo() {}

    public static void main(String[] args) {
        try {
            run();
            System.exit(0);
        } catch (Exception e) {
            e.printStackTrace(System.out);
            System.exit(1);
        }
    }

    public static void run() {
        // 1. 读取本 demo 的配置。这里沿用项目里已有的 toy.properties。
        Properties cfg = DemoProperties.load("toy.properties");
        Properties mcpCfg = DemoProperties.load("mcp-ollama.properties");
        String provider = cfg.getProperty("toy.provider", "ollama").trim();
        if (ProviderMode.parse(provider) != ProviderMode.OLLAMA) {
            AgentLog.info("当前 demo 固定走 Ollama；已忽略 toy.provider=" + provider + "，实际使用 ollama");
        }

        // 2. 读取 Ollama 的 OpenAI-compatible 地址、模型名和温度参数。
        String baseUrl = cfg.getProperty("toy.ollama.baseUrl", DEFAULT_OLLAMA_BASE_URL).trim();
        String model = cfg.getProperty("toy.ollama.model", DEFAULT_OLLAMA_MODEL).trim();
        double temperature = DemoProperties.parseDouble(cfg.getProperty("toy.ollama.temperature", "0.2"), 0.2);
        String mcpServerUrl = cfg.getProperty(
                "toy.mcp.server.url",
                mcpCfg.getProperty("toy.mcp.server.url", "http://127.0.0.1:7775")).trim();
        String task = cfg.getProperty(
                        "toy.react.prompt",
                        "请先调用 MCP 工具 now 获取当前时间，再调用 MCP 工具 add 计算 7 + 35，最后用中文总结工具调用结果。")
                .trim();

        AgentLog.info("启动 OpenManus-style Java ReAct Demo；baseUrl="
                + OllamaSpringAiProperties.normalizeOpenAiBaseUrl(baseUrl)
                + "；model=" + model + "；temperature=" + temperature);
        AgentLog.info("MCP 服务地址：" + mcpServerUrl);
        AgentLog.info("任务：\n" + task);

        // 3. 启动一个最小 Spring 上下文，只为了拿到 Spring AI 的 ChatModel。
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(DemoSpringAiApp.class)
                .web(WebApplicationType.NONE)
                .properties(OllamaSpringAiProperties.build(baseUrl, model, temperature, mcpServerUrl))
                .run()) {

            ChatModel chatModel = context.getBean(ChatModel.class);
            ChatClient chatClient = ChatClient.builder(chatModel).build();
            McpSyncClient mcpClient = getFirstMcpClient(context);

            // 4. 创建具体智能体。继承链里已经包含 Agent Loop、ReAct 决策和工具执行。
            OpenManusManusAgent agent = new OpenManusManusAgent(
                    "JavaManus",
                    chatClient,
                    new McpToolCollection(mcpClient),
                    6);

            String answer = agent.run(task);
            AgentLog.info("最终回答：\n" + answer);
        }
    }

    @SuppressWarnings("unchecked")
    private static McpSyncClient getFirstMcpClient(ConfigurableApplicationContext context) {
        List<McpSyncClient> clients = (List<McpSyncClient>) context.getBean("mcpSyncClients");
        if (clients == null || clients.isEmpty()) {
            throw new IllegalStateException("没有拿到任何 McpSyncClient，请先确认 mcp-service 已启动");
        }
        return clients.getFirst();
    }
}
