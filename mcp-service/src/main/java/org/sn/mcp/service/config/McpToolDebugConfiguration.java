package org.sn.mcp.service.config;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 启动时打印一下工具注册情况，方便确认 MCP Server 最终能看到哪些工具。
 */
@Configuration
public class McpToolDebugConfiguration {

    private static final Logger log = LoggerFactory.getLogger(McpToolDebugConfiguration.class);

    @Bean
    public CommandLineRunner logRegisteredTools(List<ToolCallbackProvider> providers) {
        return args -> {
            log.info("检测到 ToolCallbackProvider 数量={}", providers.size());
            for (ToolCallbackProvider provider : providers) {
                ToolCallback[] callbacks = provider.getToolCallbacks();
                log.info("当前 Provider 类型={}，注册工具数量={}", provider.getClass().getName(), callbacks.length);
                for (ToolCallback callback : callbacks) {
                    log.info("已注册 MCP 工具：名称={}，描述={}",
                            callback.getToolDefinition().name(),
                            callback.getToolDefinition().description());
                }
            }
        };
    }
}
