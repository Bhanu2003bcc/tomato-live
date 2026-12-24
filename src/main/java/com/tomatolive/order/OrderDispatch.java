package com.tomatolive.order;

import java.util.UUID;

/**
 * What the order module needs from dispatch; the dispatch module implements it.
 * The two "on" methods run inside the order's transaction, with the order locked.
 */
public interface OrderDispatch {

    /** True for the rider delivering this order, or who delivered it. */
    boolean isAssignedTo(UUID orderId, UUID riderId);

    void onDelivered(UUID orderId);

    void onCancelled(UUID orderId);
}
