package org.sn.mcp.service.tool;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

/**
 * 一个最小 MCP 工具集合。
 *
 * 这里故意只放几个非常简单的工具，便于学习：
 * - echo：看清楚入参和返回值怎么走
 * - add：看清楚结构化参数怎么传
 * - now：看清楚服务端执行逻辑和返回文本
 *
 * 在 Spring AI MCP Server 里，这些工具方法会被自动暴露给 MCP 客户端。
 */
@Service
public class DemoMcpTools {

    private static final Logger log = LoggerFactory.getLogger(DemoMcpTools.class);

    @Tool(description = "原样返回输入的文本")
    public String echo(String text) {
        log.info("[mcp-tool] 开始执行 echo，入参 text={}", text);
        String result = "echo from mcp-service: " + text;
        log.info("[mcp-tool] echo 执行完成，返回结果={}", result);
        return result;
    }

    @Tool(description = "把两个整数相加并返回结果")
    public String add(int a, int b) {
        log.info("[mcp-tool] 开始执行 add，入参 a={}，b={}", a, b);
        String result = String.valueOf(a + b);
        log.info("[mcp-tool] add 执行完成，返回结果={}", result);
        return result;
    }

    @Tool(description = "返回当前服务端时间，格式为 yyyy-MM-dd HH:mm:ss")
    public String now() {
        log.info("[mcp-tool] 开始执行 now");
        String result = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        log.info("[mcp-tool] now 执行完成，返回结果={}", result);
        return result;
    }
}
