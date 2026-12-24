package com.tomatolive.order;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.user.Role;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Read-only order facts for other modules, with ownership already checked. */
@Component
public class OrderAccess {

    private final OrderRepository orders;

    OrderAccess(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public BigDecimal totalForCustomer(CurrentUser caller, UUID orderId) {
        Order order = orders.findById(orderId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found"));
        caller.requireSelf(Role.CUSTOMER, order.getCustomerId());
        return order.getTotal();
    }
}
