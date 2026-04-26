package org.sn.mcp.service.config;

import org.sn.mcp.service.tool.DemoMcpTools;
import org.sn.mcp.service.tool.ExpenseMcpTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 把普通 Spring Bean 上的 @Tool 方法注册为 ToolCallbackProvider。
 *
 * 这里是 MCP Server 能真正“看到工具”的关键。
 * 仅仅写了 @Tool 方法，不代表 MCP Server 一定会自动发布；
 * 最稳妥的方式是显式把工具对象转换成 ToolCallbackProvider 暴露给容器。
 */
@Configuration
public class McpToolConfiguration {

    @Bean
    public ToolCallbackProvider demoToolCallbackProvider(
            DemoMcpTools demoMcpTools,
            ExpenseMcpTools expenseMcpTools
    ) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(demoMcpTools, expenseMcpTools)
                .build();
    }
}
