package org.sn.demo.agent.support;

import java.time.Instant;

public final class AgentLog {

    private static final boolean VERBOSE = true;

    private AgentLog() {}

    public static void info(String message) {
        if (VERBOSE) {
            System.out.println("[" + Instant.now() + "] " + message);
        }
    }
}
