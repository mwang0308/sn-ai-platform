package org.sn.demo.agent.tool;

import java.util.Map;
import org.sn.demo.agent.model.Observation;

@FunctionalInterface
public interface LocalTool {
    Observation execute(Map<String, Object> input);
}
