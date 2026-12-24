package com.tomatolive.support;

import java.time.Duration;

/**
 * Whether an order is late and which step held it up. The step is measured; why the step was slow is never
 * recorded, so no answer may claim to know it.
 *
 * @param category null when the order is not late
 * @param step     the slow step; null when not late or when no single step explains it
 * @param taken    how long that step took, or the whole order when no single step explains it
 * @param allowed  how long it may take before it counts as late
 */
record DelayReport(DelayCategory category, Step step, Duration taken, Duration allowed) {

    static final DelayReport ON_TIME = new DelayReport(null, null, null, null);

    /** Customers see these through the API and the AI, so the names are part of the contract. */
    enum DelayCategory {
        RESTAURANT_PREPARATION_DELAY, RIDER_UNAVAILABLE, RIDER_ACCEPTANCE_DELAY, PICKUP_DELAY,
        /** Never chosen: nothing in the system measures traffic. */
        TRAFFIC_DELAY,
        DELIVERY_DELAY, SYSTEM_DELAY, UNKNOWN
    }

    enum Step {
        RESTAURANT_ACCEPTANCE, PREPARATION, RIDER_SEARCH, PICKUP, DELIVERY
    }

    boolean late() {
        return category != null;
    }

    Duration overrun() {
        return taken.minus(allowed);
    }
}
