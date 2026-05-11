package org.sn.demo.agent.tool;

import org.sn.demo.agent.model.Observation;
import org.sn.demo.agent.model.ToolCall;

/**
 * 工具集合统一接口。
 *
 * ReAct Agent 不关心工具来自哪里：
 * - 可以来自本地 Java 方法
 * - 也可以来自远程 MCP 服务
 */
public interface ToolCollection {

    Observation execute(ToolCall call);

    String describe();
}
