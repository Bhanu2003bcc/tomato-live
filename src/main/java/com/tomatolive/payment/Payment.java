package com.tomatolive.payment;

import com.tomatolive.common.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
class Payment extends BaseEntity {

    private UUID orderId;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private BigDecimal amount;
    private Instant createdAt;
    private Instant updatedAt;

    protected Payment() {
    }

    Payment(UUID orderId, BigDecimal amount, Instant now) {
        super(UUID.randomUUID());
        this.orderId = orderId;
        this.status = PaymentStatus.PENDING;
        this.amount = amount;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void moveTo(PaymentStatus next, Instant now) {
        this.status = next;
        this.updatedAt = now;
    }

    UUID getOrderId() {
        return orderId;
    }

    PaymentStatus getStatus() {
        return status;
    }

    BigDecimal getAmount() {
        return amount;
    }
}
