package com.tomatolive.infrastructure.outbox;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends committed events to RabbitMQ: claim a batch, publish it, wait for the broker to confirm, then
 * mark it published. No lock is held while talking to the broker. A crash at any point leaves the
 * events unpublished, so they are sent again; consumers cope with repeats.
 */
@Component
class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH = 100;
    private static final long CONFIRM_TIMEOUT_MILLIS = Duration.ofSeconds(5).toMillis();

    private final JdbcClient jdbc;
    private final RabbitTemplate rabbit;
    private final JsonMapper json;

    OutboxPublisher(JdbcClient jdbc, RabbitTemplate rabbit, JsonMapper json) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.json = json;
    }

    @Scheduled(fixedDelayString = "PT0.2S")
    void publishPending() {
        List<EventEnvelope> batch;
        do {
            batch = claim();
            if (batch.isEmpty() || !publish(batch)) {
                return;
            }
        } while (batch.size() == BATCH);
    }

    /** SKIP LOCKED lets several instances claim different events at once. */
    private List<EventEnvelope> claim() {
        return jdbc.sql("""
                UPDATE outbox_events SET claimed_until = clock_timestamp() + interval '10 seconds'
                WHERE id IN (
                    SELECT id FROM outbox_events
                    WHERE published_at IS NULL AND (claimed_until IS NULL OR claimed_until < clock_timestamp())
                    ORDER BY created_at LIMIT :batch FOR UPDATE SKIP LOCKED)
                RETURNING id, event_type, version, aggregate_id, created_at, correlation_id, payload
                """)
                .param("batch", BATCH)
                .query((row, n) -> new EventEnvelope(row.getObject("id", UUID.class), row.getString("event_type"),
                        row.getInt("version"), row.getObject("aggregate_id", UUID.class),
                        row.getTimestamp("created_at").toInstant(), row.getString("correlation_id"),
                        json.readTree(row.getString("payload"))))
                .list().stream()
                // RETURNING gives no particular order.
                .sorted(Comparator.comparing(EventEnvelope::occurredAt)).toList();
    }

    private boolean publish(List<EventEnvelope> batch) {
        try {
            rabbit.invoke(channel -> {
                batch.forEach(event -> channel.send(EventMessaging.EXCHANGE, event.eventType(),
                        MessageBuilder.withBody(json.writeValueAsBytes(event))
                                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                                .setMessageId(event.eventId().toString()).build()));
                channel.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MILLIS);
                return null;
            });
        } catch (AmqpException e) {
            log.warn("Could not publish {} events; they will be retried: {}", batch.size(), e.toString());
            // Try again soon, rather than when the claim runs out. Some may have arrived; repeats are harmless.
            jdbc.sql("UPDATE outbox_events SET claimed_until = clock_timestamp() + interval '1 second' WHERE id IN (:ids)")
                    .param("ids", ids(batch)).update();
            return false;
        }
        jdbc.sql("UPDATE outbox_events SET published_at = clock_timestamp() WHERE id IN (:ids)")
                .param("ids", ids(batch)).update();
        return true;
    }

    private static List<UUID> ids(List<EventEnvelope> batch) {
        return batch.stream().map(EventEnvelope::eventId).toList();
    }

    @Scheduled(fixedDelayString = "PT1H")
    void deleteOldEvents() {
        jdbc.sql("DELETE FROM outbox_events WHERE published_at < clock_timestamp() - interval '7 days'").update();
    }
}
