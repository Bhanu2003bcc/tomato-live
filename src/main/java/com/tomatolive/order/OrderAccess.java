package com.tomatolive.order;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.user.Role;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Read-only order facts for other modules. */
@Component
public class OrderAccess {

    private final OrderRepository orders;
    private final OrderStatusChangeRepository history;

    OrderAccess(OrderRepository orders, OrderStatusChangeRepository history) {
        this.orders = orders;
        this.history = history;
    }

    public record OrderFacts(UUID id, UUID customerId, UUID restaurantId, OrderStatus status,
            GeoPoint deliveryLocation, List<StatusChange> history) {
    }

    public record StatusChange(OrderStatus status, Instant changedAt) {
    }

    /** Does not check who is asking; the caller must. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderFacts facts(UUID orderId) {
        Order order = orders.findById(orderId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found"));
        return new OrderFacts(order.getId(), order.getCustomerId(), order.getRestaurantId(), order.getStatus(),
                order.getDeliveryLocation(), history.findByOrderIdOrderByChangedAt(orderId).stream()
                        .map(change -> new StatusChange(change.getToStatus(), change.getChangedAt())).toList());
    }

    @Transactional(readOnly = true)
    public UUID restaurantOf(UUID orderId) {
        return orders.findById(orderId).map(Order::getRestaurantId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found"));
    }

    @Transactional(readOnly = true)
    public BigDecimal totalForCustomer(CurrentUser caller, UUID orderId) {
        Order order = orders.findById(orderId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found"));
        caller.requireSelf(Role.CUSTOMER, order.getCustomerId());
        return order.getTotal();
    }
}
