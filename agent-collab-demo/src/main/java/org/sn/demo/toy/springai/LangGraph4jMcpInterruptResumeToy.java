package org.sn.demo.toy.springai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncEdgeAction;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channels;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * LangGraph4j + MCP 演示：
 *
 * 1. 图内先检查工具参数是否完整
 * 2. 缺参数时在 graph 层发生中断，不直接执行工具
 * 3. 外层应用读取中断后的 state，向用户追问
 * 4. 用户补参后 updateState + resume
 * 5. 最终继续执行 MCP Tool
 */
public final class LangGraph4jMcpInterruptResumeToy {

    private static final boolean VERBOSE = true;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TARGET_TOOL_METHOD_NAME = "expense_create";

    private LangGraph4jMcpInterruptResumeToy() {}

    public static void main(String[] args) {
        try {
            run();
            System.exit(0);
        } catch (Exception e) {
            e.printStackTrace(System.out);
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(App.class)
                .web(WebApplicationType.NONE)
                .properties(buildProperties())
                .run()) {

            McpSyncClient client = getClient(context);
            McpSchema.Tool targetTool = findTool(client.listTools().tools(), TARGET_TOOL_METHOD_NAME);
            log("连接到 MCP 服务端，目标工具=" + targetTool.name());
            log("工具 schema：\n" + prettyJson(MAPPER.valueToTree(targetTool.inputSchema())));

            CompiledGraph<AgentState> graph = buildGraph(client, targetTool);
            RunnableConfig runConfig = RunnableConfig.builder()
                    .threadId("lg4j-mcp-demo-" + UUID.randomUUID())
                    .build();

            Map<String, Object> initialInput = Map.of(
                    "toolName", targetTool.name(),
                    "toolArgs", partialToolArgs(),
                    "requiredFields", extractRequiredFields(targetTool),
                    "missingFields", List.of(),
                    "waitingUserInput", false,
                    "toolResult", ""
            );

            log("第一次执行 graph，故意只传部分参数：" + initialInput.get("toolArgs"));
            Optional<AgentState> firstResult = graph.invoke(initialInput, runConfig);
            AgentState interruptedState = firstResult.orElseThrow(() -> new IllegalStateException("graph 没有返回 state"));

            if (!Boolean.TRUE.equals(interruptedState.<Boolean>value("waitingUserInput").orElse(false))) {
                throw new IllegalStateException("预期应该进入缺参中断，但当前 state=" + interruptedState.data());
            }

            List<String> missingFields = toStringList(interruptedState.value("missingFields").orElse(List.of()));
            log("graph 已中断，等待用户补参，缺失字段=" + missingFields);

            Map<String, Object> resumedArgs = new LinkedHashMap<>(castMap(interruptedState.value("toolArgs").orElse(Map.of())));
            collectMissingValuesFromConsole(missingFields, resumedArgs);

            RunnableConfig resumedConfig = graph.updateState(
                    runConfig,
                    Map.of(
                            "toolArgs", resumedArgs,
                            "missingFields", List.of(),
                            "waitingUserInput", false
                    ));

            log("收到用户补参，继续执行 graph，toolArgs=" + resumedArgs);
            Optional<AgentState> resumedResult = graph.invoke(GraphInput.resume(), resumedConfig);
            AgentState finalState = resumedResult.orElseThrow(() -> new IllegalStateException("resume 后没有返回 state"));
            log("graph 执行完成，最终 toolResult=\n" + finalState.<String>value("toolResult").orElse(""));
        }
    }

    private static CompiledGraph<AgentState> buildGraph(McpSyncClient client, McpSchema.Tool targetTool) throws Exception {
        Map<String, org.bsc.langgraph4j.state.Channel<?>> schema = Map.of(
                "toolName", Channels.base(() -> ""),
                "toolArgs", Channels.base(() -> new LinkedHashMap<String, Object>()),
                "requiredFields", Channels.base(() -> new ArrayList<String>()),
                "missingFields", Channels.base(() -> new ArrayList<String>()),
                "waitingUserInput", Channels.base(() -> false),
                "toolResult", Channels.base(() -> "")
        );

        StateGraph<AgentState> graph = new StateGraph<>(schema, AgentState::new)
                .addNode("validate_tool_args", AsyncNodeAction.node_async(LangGraph4jMcpInterruptResumeToy::validateToolArgs))
                .addNode("await_user_input", AsyncNodeAction.node_async(LangGraph4jMcpInterruptResumeToy::awaitUserInput))
                .addNode("execute_tool", AsyncNodeAction.node_async(state -> executeTool(client, targetTool, state)))
                .addEdge(GraphDefinition.START, "validate_tool_args")
                .addConditionalEdges(
                        "validate_tool_args",
                        AsyncEdgeAction.edge_async(LangGraph4jMcpInterruptResumeToy::routeAfterValidation),
                        Map.of(
                                "need_input", "await_user_input",
                                "ready", "execute_tool"))
                .addEdge("await_user_input", "validate_tool_args")
                .addEdge("execute_tool", GraphDefinition.END);

        MemorySaver saver = new MemorySaver();
        CompileConfig compileConfig = CompileConfig.builder()
                .checkpointSaver(saver)
                .interruptBefore("await_user_input")
                .build();

        return graph.compile(compileConfig);
    }

    private static Map<String, Object> validateToolArgs(AgentState state) {
        List<String> requiredFields = toStringList(state.value("requiredFields").orElse(List.of()));
        Map<String, Object> toolArgs = castMap(state.value("toolArgs").orElse(Map.of()));
        List<String> missingFields = requiredFields.stream()
                .filter(field -> isMissing(toolArgs.get(field)))
                .toList();

        log("node=validate_tool_args -> missingFields=" + missingFields);
        return Map.of(
                "missingFields", missingFields,
                "waitingUserInput", !missingFields.isEmpty()
        );
    }

    private static Map<String, Object> awaitUserInput(AgentState state) {
        log("node=await_user_input -> 该节点前会被 interruptBefore 截停；resume 后会再次校验参数");
        return Map.of();
    }

    private static Map<String, Object> executeTool(McpSyncClient client, McpSchema.Tool targetTool, AgentState state) {
        Map<String, Object> toolArgs = castMap(state.value("toolArgs").orElse(Map.of()));
        log("node=execute_tool -> 开始调用 MCP 工具，toolName=" + targetTool.name() + "，toolArgs=" + toolArgs);
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(targetTool.name(), toolArgs));
        return Map.of(
                "toolResult", String.valueOf(result.content()),
                "waitingUserInput", false
        );
    }

    private static boolean hasMissingFields(AgentState state) {
        List<String> missingFields = toStringList(state.value("missingFields").orElse(List.of()));
        return !missingFields.isEmpty();
    }

    private static String routeAfterValidation(AgentState state) {
        return hasMissingFields(state) ? "need_input" : "ready";
    }

    private static McpSyncClient getClient(ConfigurableApplicationContext context) {
        @SuppressWarnings("unchecked")
        List<McpSyncClient> clients = (List<McpSyncClient>) context.getBean("mcpSyncClients");
        if (clients.isEmpty()) {
            throw new IllegalStateException("没有拿到任何 McpSyncClient，请先确认 mcp-service 已启动");
        }
        return clients.getFirst();
    }

    private static Map<String, Object> partialToolArgs() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("caseId", "CASE-LG4J-001");
        args.put("sessionId", "SESSION-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        args.put("userId", "U1001");
        return args;
    }

    private static McpSchema.Tool findTool(List<McpSchema.Tool> tools, String expectedMethodName) {
        return tools.stream()
                .filter(tool -> {
                    String name = tool.name();
                    return name.equals(expectedMethodName) || name.endsWith("_" + expectedMethodName);
                })
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("没有在服务端工具列表里找到工具：" + expectedMethodName));
    }

    private static List<String> extractRequiredFields(McpSchema.Tool tool) {
        JsonNode schemaNode = MAPPER.valueToTree(tool.inputSchema());
        JsonNode requiredNode = schemaNode.path("required");
        List<String> requiredFields = new ArrayList<>();
        if (!requiredNode.isArray()) {
            return requiredFields;
        }
        requiredNode.forEach(item -> requiredFields.add(item.asText()));
        return requiredFields;
    }

    private static void collectMissingValuesFromConsole(List<String> missingFields, Map<String, Object> toolArgs) throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            for (String field : missingFields) {
                while (true) {
                    System.out.print("请输入参数 " + field + ": ");
                    String input = reader.readLine();
                    if (input == null || input.isBlank()) {
                        log("字段 " + field + " 不能为空，请重新输入");
                        continue;
                    }
                    toolArgs.put(field, input.trim());
                    break;
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            return ((List<Object>) list).stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private static boolean isMissing(Object value) {
        if (value == null) {
            return true;
        }
        return value instanceof String s && s.isBlank();
    }

    private static String prettyJson(Object value) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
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
                "spring.ai.mcp.client.name", "agent-collab-demo-langgraph-client",
                "spring.ai.mcp.client.version", "1.0.0",
                "spring.ai.mcp.client.sse.connections.demo-server.url", "http://127.0.0.1:7775",
                "spring.ai.mcp.client.sse.connections.demo-server.sse-endpoint", "/sse",
                "spring.ai.mcp.client.sse.connections.demo-server.message-endpoint", "/mcp/messages"
        );
    }

    private static void log(String msg) {
        if (!VERBOSE) {
            return;
        }
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    @SpringBootApplication
    static class App {}
}
