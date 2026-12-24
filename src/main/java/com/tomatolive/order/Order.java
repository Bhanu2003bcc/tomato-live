package com.tomatolive.order;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "orders")
public class Order extends BaseEntity {

    private UUID customerId;
    private UUID restaurantId;
    @Enumerated(EnumType.STRING)
    private OrderStatus status;
    private BigDecimal total;
    private double deliveryLat;
    private double deliveryLng;
    private String idempotencyKey;
    @JdbcTypeCode(SqlTypes.CHAR)
    private String requestHash;
    private Instant createdAt;
    private Instant updatedAt;

    protected Order() {
    }

    Order(UUID customerId, UUID restaurantId, BigDecimal total, GeoPoint delivery,
            String idempotencyKey, String requestHash, Instant now) {
        super(UUID.randomUUID());
        this.customerId = customerId;
        this.restaurantId = restaurantId;
        this.status = OrderStatus.PLACED;
        this.total = total;
        this.deliveryLat = delivery.lat();
        this.deliveryLng = delivery.lng();
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Call only after OrderStateMachine has allowed the change. */
    void moveTo(OrderStatus next, Instant now) {
        this.status = next;
        this.updatedAt = now;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getRestaurantId() {
        return restaurantId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public GeoPoint getDeliveryLocation() {
        return new GeoPoint(deliveryLat, deliveryLng);
    }

    String getRequestHash() {
        return requestHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
