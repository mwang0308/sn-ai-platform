package org.sn.demo.agent.support;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

public final class DemoProperties {

    private DemoProperties() {}

    public static Properties load(String classpathResource) {
        Properties p = new Properties();
        try (InputStream in = DemoProperties.class.getClassLoader().getResourceAsStream(classpathResource)) {
            if (in != null) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            AgentLog.info("读取 " + classpathResource + " 失败：" + e.getMessage());
        }
        return p;
    }

    public static double parseDouble(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }
}
