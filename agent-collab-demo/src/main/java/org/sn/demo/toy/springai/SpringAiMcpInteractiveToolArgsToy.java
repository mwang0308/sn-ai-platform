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
import java.util.UUID;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * 演示“调用 MCP Tool 时如果参数不全，先向用户追问，再继续调用”的最小示例。
 *
 * 重点不是模型推理，而是工具调用前的参数门禁：
 * 1. 先从 MCP Server 读取工具 schema
 * 2. 准备一份故意缺参的调用参数
 * 3. 根据 required 字段找出缺失项
 * 4. 在控制台向用户追问缺失参数
 * 5. 补齐后再真正调用远程工具
 */
public final class SpringAiMcpInteractiveToolArgsToy {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TARGET_TOOL_METHOD_NAME = "expense_create";

    private SpringAiMcpInteractiveToolArgsToy() {}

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
        McpSchema.Tool targetTool = findTool(toolsResult.tools(), TARGET_TOOL_METHOD_NAME);
        log("本次演示工具：" + targetTool.name() + " - " + targetTool.description());
        log("工具 schema：\n" + prettySchema(targetTool));

        Map<String, Object> toolArgs = new LinkedHashMap<>();
        toolArgs.put("caseId", "CASE-DEMO-001");
        toolArgs.put("sessionId", "SESSION-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        toolArgs.put("userId", "U1001");
        log("先准备一份故意缺参的调用参数：" + toolArgs);

        List<RequiredField> missingFields = findMissingRequiredFields(targetTool, toolArgs);
        if (!missingFields.isEmpty()) {
            log("发现必填参数缺失，暂停调用，先向用户追问："
                    + missingFields.stream().map(RequiredField::name).toList());
            collectMissingValuesFromConsole(missingFields, toolArgs);
        }

        log("参数已补齐，开始调用工具，最终参数：" + toolArgs);
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(targetTool.name(), toolArgs));
        log("工具调用完成，返回结果：" + result.content());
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

    private static List<RequiredField> findMissingRequiredFields(McpSchema.Tool tool, Map<String, Object> currentArgs) {
        JsonNode schemaNode = MAPPER.valueToTree(tool.inputSchema());
        JsonNode requiredNode = schemaNode.path("required");
        JsonNode propertiesNode = schemaNode.path("properties");

        List<RequiredField> missingFields = new ArrayList<>();
        if (!requiredNode.isArray()) {
            return missingFields;
        }

        for (JsonNode item : requiredNode) {
            String fieldName = item.asText();
            Object currentValue = currentArgs.get(fieldName);
            if (!isMissing(currentValue)) {
                continue;
            }

            JsonNode propertyNode = propertiesNode.path(fieldName);
            String description = propertyNode.path("description").asText(fieldName);
            String type = propertyNode.path("type").asText("string");
            missingFields.add(new RequiredField(fieldName, description, type));
        }
        return missingFields;
    }

    private static void collectMissingValuesFromConsole(List<RequiredField> missingFields, Map<String, Object> toolArgs) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            for (RequiredField field : missingFields) {
                while (true) {
                    System.out.print(buildQuestion(field));
                    String input = reader.readLine();
                    if (input == null || input.isBlank()) {
                        log("字段 " + field.name() + " 不能为空，请重新输入");
                        continue;
                    }
                    toolArgs.put(field.name(), castValue(field, input.trim()));
                    break;
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("读取用户输入失败：" + e.getMessage(), e);
        }
    }

    private static Object castValue(RequiredField field, String raw) {
        return switch (field.type()) {
            case "integer" -> Integer.parseInt(raw);
            case "number" -> Double.parseDouble(raw);
            case "boolean" -> Boolean.parseBoolean(raw);
            default -> raw;
        };
    }

    private static String buildQuestion(RequiredField field) {
        return "请输入参数 " + field.name() + "（" + field.description() + "，类型=" + field.type() + "）: ";
    }

    private static boolean isMissing(Object value) {
        if (value == null) {
            return true;
        }
        return value instanceof String s && s.isBlank();
    }

    private static String prettySchema(McpSchema.Tool tool) {
        try {
            JsonNode schemaNode = MAPPER.valueToTree(tool.inputSchema());
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(schemaNode);
        } catch (Exception e) {
            return String.valueOf(tool.inputSchema());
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
                "spring.ai.mcp.client.name", "agent-collab-demo-interactive-client",
                "spring.ai.mcp.client.version", "1.0.0",
                "spring.ai.mcp.client.sse.connections.demo-server.url", "http://127.0.0.1:7775",
                "spring.ai.mcp.client.sse.connections.demo-server.sse-endpoint", "/sse",
                "spring.ai.mcp.client.sse.connections.demo-server.message-endpoint", "/mcp/messages"
        );
    }

    private static void log(String msg) {
        System.out.println("[" + Instant.now() + "] " + msg);
    }

    private record RequiredField(String name, String description, String type) {}

    @SpringBootApplication
    static class App {}
}
