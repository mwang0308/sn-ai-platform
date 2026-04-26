package org.sn.platform.ai.internal.config;

import org.sn.platform.common.mq.KbPublishMqConstants;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class KbPublishMqConfig {

    @Bean
    public DirectExchange kbPublishExchange() {
        return new DirectExchange(KbPublishMqConstants.EXCHANGE, true, false);
    }

    @Bean
    public Queue kbPublishQueue() {
        return QueueBuilder.durable(KbPublishMqConstants.QUEUE).build();
    }

    @Bean
    public Binding kbPublishBinding(Queue kbPublishQueue, DirectExchange kbPublishExchange) {
        return BindingBuilder.bind(kbPublishQueue).to(kbPublishExchange).with(KbPublishMqConstants.ROUTING_KEY);
    }

    @Bean
    public MessageConverter rabbitMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
