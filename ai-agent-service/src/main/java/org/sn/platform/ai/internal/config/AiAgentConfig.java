package org.sn.platform.ai.internal.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({RouterSemanticProperties.class, ReactAgentProperties.class, ExpenseGraphProperties.class})
public class AiAgentConfig {
}
