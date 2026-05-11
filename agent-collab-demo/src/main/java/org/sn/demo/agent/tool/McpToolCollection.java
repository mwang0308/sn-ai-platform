package org.sn.demo.agent.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.sn.demo.agent.model.Observation;
import org.sn.demo.agent.model.ToolCall;
import org.sn.demo.agent.support.AgentLog;

/**
 * 远程 MCP 工具集合。
 *
 * 这个类不再写死本地工具逻辑，而是：
 * 1. 通过 McpSyncClient 连接 mcp-service。
 * 2. 调用 listTools() 获取服务端真实工具清单。
 * 3. ReAct 的 Action 阶段调用 callTool() 执行远程 MCP 工具。
 */
public final class McpToolCollection implements ToolCollection {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final McpSyncClient client;
    private final Map<String, McpSchema.Tool> toolsByName = new LinkedHashMap<>();

    public McpToolCollection(McpSyncClient client) {
        this.client = client;
        List<McpSchema.Tool> tools = client.listTools().tools();
        for (McpSchema.Tool tool : tools) {
            toolsByName.put(tool.name(), tool);
        }
        AgentLog.info("已连接 MCP 服务，服务端信息：" + client.getServerInfo());
        AgentLog.info("从 MCP 服务读取到 " + toolsByName.size() + " 个工具");
    }

    @Override
    public Observation execute(ToolCall call) {
        if (call == null || call.toolName() == null || call.toolName().isBlank()) {
            return new Observation("MCP 工具调用失败：toolName 为空。");
        }

        String realToolName = findRealToolName(call.toolName());
        if (realToolName == null) {
            return new Observation("MCP 工具调用失败：服务端没有这个工具：" + call.toolName()
                    + "\n可用工具：" + toolsByName.keySet());
        }

        Map<String, Object> args = call.toolInput() == null ? Map.of() : call.toolInput();
        try {
            AgentLog.info("准备调用 MCP 工具【" + realToolName + "】，参数=" + args);
            McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(realToolName, args));
            return new Observation("MCP 工具【" + realToolName + "】返回：" + result.content());
        } catch (Exception e) {
            return new Observation("MCP 工具调用异常：工具=" + realToolName
                    + "，异常=" + e.getClass().getSimpleName() + "：" + e.getMessage());
        }
    }

    @Override
    public String describe() {
        if (toolsByName.isEmpty()) {
            return "MCP 服务当前没有返回任何工具。";
        }

        StringBuilder sb = new StringBuilder();
        int index = 1;
        for (McpSchema.Tool tool : toolsByName.values()) {
            sb.append(index++).append(". ").append(tool.name()).append('\n');
            sb.append("   - 来源: mcp-service 远程工具\n");
            sb.append("   - 用途: ").append(tool.description()).append('\n');
            sb.append("   - 输入 JSON Schema: ").append(toJson(tool.inputSchema())).append("\n");
        }
        return sb.toString().trim();
    }

    private String findRealToolName(String requestedToolName) {
        if (toolsByName.containsKey(requestedToolName)) {
            return requestedToolName;
        }
        return toolsByName.keySet().stream()
                // Spring AI MCP 有时会给工具名前面加服务名前缀，这里兼容模型只返回方法名的情况。
                .filter(name -> name.endsWith("_" + requestedToolName))
                .findFirst()
                .orElse(null);
    }

    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }
}
