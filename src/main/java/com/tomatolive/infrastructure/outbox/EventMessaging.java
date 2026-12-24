package com.tomatolive.infrastructure.outbox;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Every domain event goes to one topic exchange, with the event type as routing key. */
@Configuration
public class EventMessaging {

    public static final String EXCHANGE = "tomato.events";

    @Bean
    TopicExchange eventExchange() {
        return new TopicExchange(EXCHANGE);
    }
}
