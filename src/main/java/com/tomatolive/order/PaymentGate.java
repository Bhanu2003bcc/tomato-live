package com.tomatolive.order;

import java.util.UUID;

/** What the order module needs to know about payments. The payment module will implement it. */
public interface PaymentGate {

    boolean isPaid(UUID orderId);
}
