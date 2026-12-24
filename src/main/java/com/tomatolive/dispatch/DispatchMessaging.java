package com.tomatolive.dispatch;

import com.tomatolive.order.OrderStatus;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class DispatchMessaging {

    static final String QUEUE = "dispatch.requests";
    /** Messages that kept failing wait here for a person to look at. */
    static final String DEAD_QUEUE = "dispatch.requests.dead";
    static final String REQUESTED = "DispatchRequested";

    @Bean
    Declarables dispatchTopology(TopicExchange eventExchange) {
        Queue dead = QueueBuilder.durable(DEAD_QUEUE).build();
        Queue requests = QueueBuilder.durable(QUEUE)
                .deadLetterExchange("").deadLetterRoutingKey(DEAD_QUEUE).build();
        Binding ready = BindingBuilder.bind(requests).to(eventExchange).with(OrderStatus.READY.eventType());
        Binding requested = BindingBuilder.bind(requests).to(eventExchange).with(REQUESTED);
        return new Declarables(dead, requests, ready, requested);
    }
}
