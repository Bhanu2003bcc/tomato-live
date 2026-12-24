package com.tomatolive.payment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

final class PaymentDtos {

    static final String SUCCEEDED = "payment.succeeded";
    static final String FAILED = "payment.failed";

    private PaymentDtos() {
    }

    /** Fields are strings where a wrong value needs its own answer rather than a parsing error. */
    record WebhookEvent(@Schema(example = "evt_123") String id,
            @Schema(example = SUCCEEDED, description = SUCCEEDED + " or " + FAILED) String type, Data data) {

        record Data(@Schema(format = "uuid") String orderId,
                @Schema(example = "300.00", description = "Must equal the order's total") BigDecimal amount) {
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

    record MockPaymentRequest(@Schema(example = "true") @NotNull Boolean succeed) {
    }
}
