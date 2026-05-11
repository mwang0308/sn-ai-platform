package org.sn.demo.agent.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public final class AgentDecisionPayload {
    public String decision;
    public String thought;
    public String toolName;
    public Map<String, Object> toolInput;
    public String finalAnswer;
}
