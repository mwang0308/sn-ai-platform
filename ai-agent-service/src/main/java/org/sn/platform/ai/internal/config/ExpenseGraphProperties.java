package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sn.agent.expense.graph")
public class ExpenseGraphProperties {

    /**
     * LangGraph4j checkpoint 持久化目录。
     */
    private String checkpointDir = "./data/langgraph-checkpoints/expense";

    public String getCheckpointDir() {
        return checkpointDir;
    }

    public void setCheckpointDir(String checkpointDir) {
        this.checkpointDir = checkpointDir;
    }
}
