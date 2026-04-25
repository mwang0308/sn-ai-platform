package org.sn.demo.toy.springai;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Spring AI MCP Client 最小示例。
 *
 * 目标很简单：
 * - 连接独立运行的 mcp-service 模块
 * - 查看服务端发布了哪些工具
 * - 直接调用其中几个工具
 *
 * 这个例子故意不接入大模型，只演示“客户端如何连 MCP 服务并调用工具”。
 */
public final class SpringAiMcpClientToy {

    private SpringAiMcpClientToy() {}

    public static void main(String[] args) {
        ConfigurableApplicationContext context = new SpringApplicationBuilder(App.class)
                .web(WebApplicationType.NONE)
                .properties(buildProperties())
                .run(args);

        try {
            run(context);
        } finally {
            context.close();
        }
    }

    private static void run(ConfigurableApplicationContext context) {
        @SuppressWarnings("unchecked")
        List<McpSyncClient> clients = (List<McpSyncClient>) context.getBean("mcpSyncClients");
        if (clients.isEmpty()) {
            log("没有拿到任何 McpSyncClient，请先确认 mcp-service 已启动");
            return;
        }

        McpSyncClient client = clients.getFirst();
        log("连接到 MCP 服务端，serverInfo=" + client.getServerInfo());

        McpSchema.ListToolsResult toolsResult = client.listTools();
        log("服务端工具列表：");
        for (McpSchema.Tool tool : toolsResult.tools()) {
            log(" - " + tool.name() + " : " + tool.description());
        }

        String echoToolName = findToolName(toolsResult.tools(), "echo");
        String addToolName = findToolName(toolsResult.tools(), "add");
        String nowToolName = findToolName(toolsResult.tools(), "now");

        McpSchema.CallToolResult echoResult = client.callTool(new McpSchema.CallToolRequest(
                echoToolName,
                Map.of("text", "你好，这是 agent-collab-demo 发起的 MCP 调用")));
        log("调用 echo 返回：" + echoResult.content());

        McpSchema.CallToolResult addResult = client.callTool(new McpSchema.CallToolRequest(
                addToolName,
                Map.of("a", 7, "b", 35)));
        log("调用 add 返回：" + addResult.content());

        McpSchema.CallToolResult nowResult = client.callTool(new McpSchema.CallToolRequest(
                nowToolName,
                Map.of()));
        log("调用 now 返回：" + nowResult.content());
    }

    private static String findToolName(List<McpSchema.Tool> tools, String expectedMethodName) {
        return tools.stream()
                .map(McpSchema.Tool::name)
                // Spring AI 可能会给远端工具名加前缀，这里做一次兼容匹配。
                .filter(name -> name.equals(expectedMethodName) || name.endsWith("_" + expectedMethodName))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("没有在服务端工具列表里找到工具：" + expectedMethodName));
    }

    private static Map<String, Object> buildProperties() {
        return Map.of(
                "spring.main.banner-mode", "off",
                "spring.autoconfigure.exclude",
                String.join(
                        ",",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiAutoConfiguration",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiImageAutoConfiguration",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiModerationAutoConfiguration",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioSpeechAutoConfiguration",
                        "org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAgentAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAsyncToolCallingManagerAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeChatAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeEmbeddingAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeRerankAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeImageAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeVideoAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAudioSpeechAutoConfiguration",
                        "com.alibaba.cloud.ai.autoconfigure.dashscope.DashScopeAudioTranscriptionAutoConfiguration"),
                "spring.ai.mcp.client.enabled", "true",
                "spring.ai.mcp.client.type", "SYNC",
                "spring.ai.mcp.client.name", "agent-collab-demo-client",
                "spring.ai.mcp.client.version", "1.0.0",
                "spring.ai.mcp.client.sse.connections.demo-server.url", "http://127.0.0.1:8091",
                "spring.ai.mcp.client.sse.connections.demo-server.sse-endpoint", "/sse",
                "spring.ai.mcp.client.sse.connections.demo-server.message-endpoint", "/mcp/messages"
        );
    }

    private static void log(String msg) {
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    @SpringBootApplication
    static class App {}
}
