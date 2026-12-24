package com.tomatolive.payment;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.infrastructure.outbox.Outbox;
import com.tomatolive.order.OrderLocks;
import com.tomatolive.order.OrderPayments;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.payment.PaymentDtos.Outcome;
import com.tomatolive.payment.PaymentDtos.WebhookEvent;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PaymentService implements OrderPayments {

    private final PaymentRepository payments;
    private final OrderLocks orders;
    private final Outbox outbox;
    private final JdbcClient jdbc;
    private final Clock clock;

    PaymentService(PaymentRepository payments, OrderLocks orders, Outbox outbox, JdbcClient jdbc, Clock clock) {
        this.payments = payments;
        this.orders = orders;
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void open(UUID orderId, BigDecimal amount) {
        payments.save(new Payment(orderId, amount, clock.instant()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isPaid(UUID orderId) {
        return payments.existsByOrderIdAndStatus(orderId, PaymentStatus.SUCCEEDED);
    }

    /** The provider is a mock, so recording the refund is the whole refund. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void refundIfPaid(UUID orderId) {
        Payment payment = find(orderId);
        if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
            move(payment, PaymentStatus.REFUNDED, "PaymentRefunded");
        }
    }

    /**
     * Applies an event whose signature has been verified. If anything is refused, the transaction rolls
     * back and the event ID stays unused, so a corrected delivery can still succeed.
     */
    @Transactional
    public Outcome handle(WebhookEvent event) {
        requireText(event.id(), 255, "id");
        requireText(event.type(), 100, "type");
        boolean succeeded = event.type().equals(PaymentDtos.SUCCEEDED);
        if (!succeeded && !event.type().equals(PaymentDtos.FAILED)) {
            return Outcome.IGNORED;
        }
        UUID orderId = orderId(event);
        // The same lock as status changes and cancellation, so payment cannot race with either.
        OrderStatus orderStatus = orders.lock(orderId).orElseThrow(PaymentService::unknownOrder);
        if (!claim(event, orderId)) {
            return Outcome.DUPLICATE;
        }
        Payment payment = find(orderId);
        return succeeded ? succeed(payment, event.data().amount(), orderStatus) : fail(payment);
    }

    private Outcome succeed(Payment payment, BigDecimal amount, OrderStatus orderStatus) {
        if (amount == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "data.amount is required");
        }
        // compareTo treats 100, 100.0 and 100.00 as equal; equals does not.
        if (payment.getAmount().compareTo(amount) != 0) {
            throw new ApiException(ErrorCode.AMOUNT_MISMATCH, "Amount does not match the order total");
        }
        if (payment.getStatus() == PaymentStatus.SUCCEEDED || payment.getStatus() == PaymentStatus.REFUNDED) {
            return Outcome.IGNORED;
        }
        move(payment, PaymentStatus.SUCCEEDED, "PaymentSucceeded");
        if (orderStatus == OrderStatus.CANCELLED) {
            move(payment, PaymentStatus.REFUNDED, "PaymentRefunded");
        }
        return Outcome.PROCESSED;
    }

    private Outcome fail(Payment payment) {
        // A late failure event must not undo a successful payment.
        if (payment.getStatus() != PaymentStatus.PENDING) {
            return Outcome.IGNORED;
        }
        move(payment, PaymentStatus.FAILED, "PaymentFailed");
        return Outcome.PROCESSED;
    }

    /** Returns false if the event ID was already used. A simultaneous duplicate waits here for the first. */
    private boolean claim(WebhookEvent event, UUID orderId) {
        return jdbc.sql("""
                INSERT INTO payment_webhook_events (event_id, event_type, order_id, received_at)
                VALUES (:id, :type, :orderId, :now) ON CONFLICT (event_id) DO NOTHING
                """)
                .param("id", event.id()).param("type", event.type()).param("orderId", orderId)
                .param("now", Timestamp.from(clock.instant()))
                .update() == 1;
    }

    private void move(Payment payment, PaymentStatus next, String eventType) {
        payment.moveTo(next, clock.instant());
        outbox.append(eventType, payment.getOrderId(),
                Map.of("order_id", payment.getOrderId(), "amount", payment.getAmount()));
    }

    private Payment find(UUID orderId) {
        return payments.findByOrderId(orderId)
                .orElseThrow(() -> new IllegalStateException("Order " + orderId + " has no payment"));
    }

    private static UUID orderId(WebhookEvent event) {
        if (event.data() == null || event.data().orderId() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "data.order_id is required");
        }
        try {
            return UUID.fromString(event.data().orderId());
        } catch (IllegalArgumentException e) {
            throw unknownOrder();
        }
    }

    private static void requireText(String value, int maxLength, String field) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, field + " must be 1 to " + maxLength + " characters");
        }
    }

    private static ApiException unknownOrder() {
        return new ApiException(ErrorCode.NOT_FOUND, "Order not found");
    }
}
