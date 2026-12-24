package com.tomatolive.dispatch;

import com.tomatolive.common.web.CorrelationIdFilter;
import com.tomatolive.infrastructure.outbox.EventEnvelope;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Runs dispatch outside any HTTP request. A message that keeps failing goes to the dead-letter queue. */
@Component
class DispatchWorker {

    private final DispatchService dispatch;
    private final JsonMapper json;

    DispatchWorker(DispatchService dispatch, JsonMapper json) {
        this.dispatch = dispatch;
        this.json = json;
    }

    @RabbitListener(queues = DispatchMessaging.QUEUE)
    void onMessage(Message message) {
        EventEnvelope event = json.readValue(message.getBody(), EventEnvelope.class);
        if (event.correlationId() != null) {
            MDC.put(CorrelationIdFilter.MDC_KEY, event.correlationId());
        }
        try {
            dispatch.dispatch(event.aggregateId());
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_KEY);
        }
    }
}
