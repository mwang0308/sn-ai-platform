package org.sn.mcp.service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 独立 MCP 服务模块入口。
 *
 * 这个模块的职责很单一：
 * - 作为一个独立 Spring Boot 进程启动
 * - 对外暴露 MCP Server 端点
 * - 发布若干 MCP 工具，供其它模块或外部客户端调用
 */
@SpringBootApplication
public class McpServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(McpServiceApplication.class, args);
    }
}
