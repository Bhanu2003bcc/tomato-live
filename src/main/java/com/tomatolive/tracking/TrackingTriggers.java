package com.tomatolive.tracking;

import com.tomatolive.infrastructure.outbox.EventEnvelope;
import com.tomatolive.rider.RiderLocations;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tells this server's hub when something changed. Unlike dispatch, where one worker handles each message,
 * every server needs every trigger, because any of them may hold the customer's connection.
 */
@Component
class TrackingTriggers {

    private static final Logger log = LoggerFactory.getLogger(TrackingTriggers.class);

    private final TrackingHub hub;
    private final JsonMapper json;
    private final RedisMessageListenerContainer riderMovements;

    TrackingTriggers(TrackingHub hub, JsonMapper json, RedisMessageListenerContainer riderMovements) {
        this.hub = hub;
        this.json = json;
        this.riderMovements = riderMovements;
    }

    /** Started here, not by Spring, because a failure at startup would stop the whole application. */
    @Scheduled(fixedDelayString = "PT5S")
    void listenForRiderMovements() {
        if (riderMovements.isRunning()) {
            return;
        }
        try {
            riderMovements.start();
        } catch (RuntimeException e) {
            log.warn("Cannot listen for rider movements yet; will retry: {}", e.toString());
            // Clears the half-started state, so the next attempt really tries again.
            riderMovements.stop();
        }
    }

    @RabbitListener(queues = "#{trackingQueue.name}", concurrency = "1")
    void onEvent(Message message) {
        hub.orderChanged(json.readValue(message.getBody(), EventEnvelope.class).aggregateId());
    }

    @Configuration
    static class Wiring {

        /** Private to this server and deleted with it. Missed messages are repaired by the hub's tick. */
        @Bean
        Queue trackingQueue() {
            return new AnonymousQueue();
        }

        @Bean
        Binding trackingBinding(Queue trackingQueue, TopicExchange eventExchange) {
            return BindingBuilder.bind(trackingQueue).to(eventExchange).with("#");
        }

        @Bean
        RedisMessageListenerContainer riderMovements(RedisConnectionFactory redis, TrackingHub hub) {
            RedisMessageListenerContainer container = new RedisMessageListenerContainer();
            container.setConnectionFactory(redis);
            container.setAutoStartup(false);
            container.addMessageListener((message, pattern) -> hub.riderMoved(
                    UUID.fromString(new String(message.getBody(), StandardCharsets.UTF_8))),
                    new ChannelTopic(RiderLocations.MOVED_CHANNEL));
            return container;
        }
    }
}
