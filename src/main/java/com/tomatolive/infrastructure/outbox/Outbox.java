package com.tomatolive.infrastructure.outbox;

import com.tomatolive.common.web.CorrelationIdFilter;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Records events that must be published if, and only if, the surrounding transaction commits. */
@Component
public class Outbox {

    private static final int VERSION = 1;

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;

    Outbox(JdbcClient jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    /** MANDATORY makes it an error to call this outside a transaction, where it could not be atomic. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String eventType, UUID aggregateId, Map<String, ?> payload) {
        jdbc.sql("""
                INSERT INTO outbox_events (id, aggregate_id, event_type, version, payload, correlation_id, created_at)
                VALUES (:id, :aggregateId, :type, :version, CAST(:payload AS jsonb), :correlationId, :createdAt)
                """)
                .param("id", UUID.randomUUID())
                .param("aggregateId", aggregateId)
                .param("type", eventType)
                .param("version", VERSION)
                .param("payload", json.writeValueAsString(payload))
                .param("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY))
                .param("createdAt", Timestamp.from(clock.instant()))
                .update();
    }
}
