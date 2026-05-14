package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 统一封装 MCP 工具查找与执行，避免业务代码直接操作 ToolCallback。
 */
@Service
public class McpToolExecutorService {

    private static final Logger log = LoggerFactory.getLogger(McpToolExecutorService.class);

    private final ToolCallbackProvider mcpToolCallbacks;
    private final ObjectMapper objectMapper;

    public McpToolExecutorService(
            @Qualifier("mcpToolCallbacks") ToolCallbackProvider mcpToolCallbacks,
            ObjectMapper objectMapper
    ) {
        this.mcpToolCallbacks = mcpToolCallbacks;
        this.objectMapper = objectMapper;
    }

    public ToolExecutionResult execute(String requestedToolName, Map<String, Object> arguments) {
        if (!StringUtils.hasText(requestedToolName)) {
            throw new IllegalArgumentException("requestedToolName 不能为空");
        }
        ToolCallback callback = findToolCallback(requestedToolName);
        if (callback == null) {
            log.warn("[McpToolExecutor] 未找到 MCP 工具 requestedToolName={} availableTools={}",
                    requestedToolName, availableToolNames());
            throw new IllegalArgumentException("未找到 MCP 工具: " + requestedToolName);
        }
        Map<String, Object> payload = arguments == null ? Map.of() : new LinkedHashMap<>(arguments);
        try {
            String requestJson = objectMapper.writeValueAsString(payload);
            String responseText = normalizeMcpResponseText(callback.call(requestJson));
            return new ToolExecutionResult(
                    callback.getToolDefinition().name(),
                    displayName(callback.getToolDefinition().name()),
                    requestJson,
                    responseText
            );
        } catch (Exception ex) {
            throw new IllegalStateException("调用 MCP 工具失败: " + requestedToolName, ex);
        }
    }

    String normalizeMcpResponseText(String responseText) {
        if (!StringUtils.hasText(responseText)) {
            return responseText;
        }
        try {
            JsonNode root = objectMapper.readTree(responseText);
            JsonNode textNode = null;
            if (root.isArray() && !root.isEmpty()) {
                textNode = root.get(0).get("text");
            } else if (root.isObject()) {
                JsonNode content = root.get("content");
                if (content != null && content.isArray() && !content.isEmpty()) {
                    textNode = content.get(0).get("text");
                } else if (root.size() == 1) {
                    textNode = root.get("text");
                }
            }
            if (textNode == null || !textNode.isTextual()) {
                return responseText;
            }
            String text = textNode.asText();
            return isJson(text) ? text : responseText;
        } catch (Exception ex) {
            return responseText;
        }
    }

    private boolean isJson(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        try {
            objectMapper.readTree(text);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private ToolCallback findToolCallback(String requestedToolName) {
        String normalized = requestedToolName.trim().toLowerCase(Locale.ROOT);
        for (ToolCallback callback : mcpToolCallbacks.getToolCallbacks()) {
            String qualifiedName = callback.getToolDefinition().name();
            String qualified = qualifiedName.toLowerCase(Locale.ROOT);
            if (qualified.equals(normalized)
                    || qualified.endsWith("_" + normalized)
                    || qualified.endsWith("." + normalized)
                    || qualified.endsWith("-" + normalized)
                    || shortToolName(qualifiedName).equalsIgnoreCase(normalized)
                    || displayName(qualifiedName).equalsIgnoreCase(normalized)) {
                return callback;
            }
        }
        return null;
    }

    private String availableToolNames() {
        return java.util.Arrays.stream(mcpToolCallbacks.getToolCallbacks())
                .map(callback -> callback.getToolDefinition().name())
                .collect(Collectors.joining(","));
    }

    private static String displayName(String qualifiedName) {
        String shortName = shortToolName(qualifiedName);
        return shortName.isBlank() ? qualifiedName : shortName;
    }

    private static String shortToolName(String qualifiedName) {
        if (!StringUtils.hasText(qualifiedName)) {
            return "";
        }
        if (qualifiedName.startsWith("shared-server_") && qualifiedName.length() > "shared-server_".length()) {
            return qualifiedName.substring("shared-server_".length());
        }
        if (qualifiedName.startsWith("shared_mcp_service_") && qualifiedName.length() > "shared_mcp_service_".length()) {
            return qualifiedName.substring("shared_mcp_service_".length());
        }
        int idx = qualifiedName.lastIndexOf('_');
        if (idx >= 0 && idx + 1 < qualifiedName.length()) {
            return qualifiedName.substring(idx + 1);
        }
        return qualifiedName;
    }

    public record ToolExecutionResult(
            String qualifiedToolName,
            String displayToolName,
            String requestJson,
            String responseText
    ) {
        public Map<String, Object> summary() {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("tool", displayToolName);
            data.put("qualifiedToolName", qualifiedToolName);
            data.put("responseText", responseText);
            return Map.copyOf(data);
        }
    }
}
