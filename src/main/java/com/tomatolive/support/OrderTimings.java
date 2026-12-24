package com.tomatolive.support;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.order.OrderStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * When each step of an order happened. A step that has not happened is null.
 *
 * @param readAt         database time of the reading, used as "now" for steps still in progress
 * @param offersOpen     total time riders spent holding an offer for this order
 * @param failedSearches how often dispatch looked for a rider and found nobody
 */
record OrderTimings(UUID orderId, UUID customerId, OrderStatus status, BigDecimal total, int itemCount,
        GeoPoint restaurant, GeoPoint destination, Instant readAt, Instant placedAt, Instant paidAt,
        Instant acceptedAt, Instant readyAt, Instant assignedAt, Instant pickedUpAt, Instant deliveredAt,
        Instant cancelledAt, int offers, Duration offersOpen, int failedSearches) {
}
