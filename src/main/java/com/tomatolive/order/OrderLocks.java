package com.tomatolive.order;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lets other modules lock an order before changing data that belongs to it. Always lock the order first. */
@Component
public class OrderLocks {

    private final OrderRepository orders;

    OrderLocks(OrderRepository orders) {
        this.orders = orders;
    }

    /** Holds the order's row lock until the caller's transaction ends. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<OrderStatus> lock(UUID orderId) {
        return orders.findForUpdate(orderId).map(Order::getStatus);
    }
}
