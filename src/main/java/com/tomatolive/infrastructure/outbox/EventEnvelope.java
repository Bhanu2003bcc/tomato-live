package com.tomatolive.infrastructure.outbox;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** The message format of every event. Delivery may repeat, so consumers must be idempotent. */
public record EventEnvelope(UUID eventId, String eventType, int version, UUID aggregateId,
        Instant occurredAt, String correlationId, JsonNode payload) {
}
