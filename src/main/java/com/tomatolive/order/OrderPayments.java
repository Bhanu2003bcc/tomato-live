package com.tomatolive.order;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What the order module needs from payments; the payment module implements it.
 * Every call happens inside the order's transaction, with the order new or locked.
 */
public interface OrderPayments {

    void open(UUID orderId, BigDecimal amount);

    boolean isPaid(UUID orderId);

    void refundIfPaid(UUID orderId);
}
