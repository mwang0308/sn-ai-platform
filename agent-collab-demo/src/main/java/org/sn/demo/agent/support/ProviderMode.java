package org.sn.demo.agent.support;

import java.util.Locale;

public enum ProviderMode {
    OLLAMA,
    OTHER;

    public static ProviderMode parse(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return "ollama".equals(value) ? OLLAMA : OTHER;
    }
}
