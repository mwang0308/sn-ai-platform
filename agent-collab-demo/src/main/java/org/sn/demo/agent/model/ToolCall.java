package org.sn.demo.agent.model;

import java.util.Map;

public record ToolCall(String toolName, Map<String, Object> toolInput) {}
