package com.tomatolive.order;

import com.tomatolive.common.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One row of an order's audit history. The first row has no previous status. */
@Entity
@Table(name = "order_status_history")
class OrderStatusChange extends BaseEntity {

    private UUID orderId;
    @Enumerated(EnumType.STRING)
    private OrderStatus fromStatus;
    @Enumerated(EnumType.STRING)
    private OrderStatus toStatus;
    private UUID actorId;
    private Instant changedAt;

    protected OrderStatusChange() {
    }

    OrderStatusChange(UUID orderId, OrderStatus from, OrderStatus to, UUID actorId, Instant changedAt) {
        super(UUID.randomUUID());
        this.orderId = orderId;
        this.fromStatus = from;
        this.toStatus = to;
        this.actorId = actorId;
        this.changedAt = changedAt;
    }

    OrderStatus getToStatus() {
        return toStatus;
    }

    Instant getChangedAt() {
        return changedAt;
    }
}
