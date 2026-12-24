package com.tomatolive.support;

import com.tomatolive.order.OrderStatus;
import com.tomatolive.tracking.TrackingView;

/** Everything support may say about an order. */
record SupportFacts(OrderTimings timings, TrackingView tracking, DelayReport delay) {

    OrderStatus status() {
        return timings.status();
    }

    /** An active assignment is recorded right now. */
    boolean riderAssigned() {
        return !status().isFinal() && timings.assignedAt() != null;
    }

    /** Whole minutes, rounded up; null when no estimate is possible. */
    Long etaMinutes() {
        Long seconds = tracking.eta().etaSeconds();
        return seconds == null || status().isFinal() ? null : Math.max(1, Math.ceilDiv(seconds, 60L));
    }
}
