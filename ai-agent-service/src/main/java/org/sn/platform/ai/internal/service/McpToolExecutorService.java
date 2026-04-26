package org.sn.platform.ai.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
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
            throw new IllegalArgumentException("未找到 MCP 工具: " + requestedToolName);
        }
        Map<String, Object> payload = arguments == null ? Map.of() : Map.copyOf(arguments);
        try {
            String requestJson = objectMapper.writeValueAsString(payload);
            String responseText = callback.call(requestJson);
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

    private ToolCallback findToolCallback(String requestedToolName) {
        String normalized = requestedToolName.trim().toLowerCase(Locale.ROOT);
        for (ToolCallback callback : mcpToolCallbacks.getToolCallbacks()) {
            String qualifiedName = callback.getToolDefinition().name();
            String shortName = shortToolName(qualifiedName);
            if (qualifiedName.equalsIgnoreCase(normalized)
                    || shortName.equalsIgnoreCase(normalized)
                    || displayName(qualifiedName).equalsIgnoreCase(normalized)) {
                return callback;
            }
        }
        return null;
    }

    private static String displayName(String qualifiedName) {
        String shortName = shortToolName(qualifiedName);
        return shortName.isBlank() ? qualifiedName : shortName;
    }

    private static String shortToolName(String qualifiedName) {
        if (!StringUtils.hasText(qualifiedName)) {
            return "";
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
