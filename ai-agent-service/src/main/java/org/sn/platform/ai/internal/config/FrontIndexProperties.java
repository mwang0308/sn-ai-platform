package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sn.ai.front-index")
public record FrontIndexProperties(
        boolean llmEnabled
) {
}
