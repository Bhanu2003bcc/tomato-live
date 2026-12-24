package com.tomatolive.payment;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

final class PaymentDtos {

    static final String SUCCEEDED = "payment.succeeded";
    static final String FAILED = "payment.failed";

    private PaymentDtos() {
    }

    /** Fields are strings where a wrong value needs its own answer rather than a parsing error. */
    record WebhookEvent(String id, String type, Data data) {

        record Data(String orderId, BigDecimal amount) {
        }
    }

    record WebhookResponse(Outcome result) {
    }

    enum Outcome {
        /** The payment changed. */
        PROCESSED,
        /** This event ID was handled before. */
        DUPLICATE,
        /** Genuine, but there was nothing to do. */
        IGNORED
    }

    record MockPaymentRequest(@NotNull Boolean succeed) {
    }
}
