package org.sn.platform.ai.internal.trace;

import java.time.Instant;
import java.util.Map;
import org.sn.platform.ai.internal.dto.exec.AgentStepLogDto;

/**
 * ReAct 轨迹工具：把 Thought / Action / Observation 统一记录到 steps。
 * <p>
 * 注意：不改变对外 DTO 结构，只在 data 里增加 reactType 字段，避免网关反序列化失败。
 */
public final class ReAct {

    public static final String KEY_REACT_TYPE = "reactType";
    public static final String KEY_LOOP_ITERATION = "iteration";
    public static final String KEY_LOOP_MAX_STEPS = "maxSteps";
    public static final String KEY_LOOP_SHOULD_CONTINUE = "shouldContinue";
    public static final String KEY_LOOP_STOP_REASON = "stopReason";
    public static final String TYPE_THOUGHT = "THOUGHT";
    public static final String TYPE_ACTION = "ACTION";
    public static final String TYPE_OBSERVATION = "OBSERVATION";

    private ReAct() {
    }

    public static AgentStepLogDto thought(String step, String message, Map<String, Object> data) {
        return new AgentStepLogDto(step, message, Instant.now(), withType(data, TYPE_THOUGHT));
    }

    public static AgentStepLogDto action(String step, String message, Map<String, Object> data) {
        return new AgentStepLogDto(step, message, Instant.now(), withType(data, TYPE_ACTION));
    }

    public static AgentStepLogDto observation(String step, String message, Map<String, Object> data) {
        return new AgentStepLogDto(step, message, Instant.now(), withType(data, TYPE_OBSERVATION));
    }

    public static Map<String, Object> loop(int iteration, int maxSteps, boolean shouldContinue, String stopReason) {
        java.util.HashMap<String, Object> m = new java.util.HashMap<>();
        m.put(KEY_LOOP_ITERATION, iteration);
        m.put(KEY_LOOP_MAX_STEPS, maxSteps);
        m.put(KEY_LOOP_SHOULD_CONTINUE, shouldContinue);
        if (stopReason != null && !stopReason.isBlank()) {
            m.put(KEY_LOOP_STOP_REASON, stopReason);
        }
        return java.util.Collections.unmodifiableMap(m);
    }

    private static Map<String, Object> withType(Map<String, Object> data, String type) {
        if (data == null || data.isEmpty()) {
            return Map.of(KEY_REACT_TYPE, type);
        }
        java.util.HashMap<String, Object> m = new java.util.HashMap<>(data);
        m.put(KEY_REACT_TYPE, type);
        return java.util.Collections.unmodifiableMap(m);
    }
}
