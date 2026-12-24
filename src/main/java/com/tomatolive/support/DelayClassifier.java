package com.tomatolive.support;

import com.tomatolive.order.OrderStatus;
import com.tomatolive.support.DelayReport.DelayCategory;
import com.tomatolive.support.DelayReport.Step;
import com.tomatolive.support.SupportProperties.Limits;
import com.tomatolive.tracking.TrackingService;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Fixed rules over recorded times. The step that ran furthest over its limit names the delay. */
@Component
class DelayClassifier {

    private final Limits limits;
    private final TrackingService tracking;

    DelayClassifier(SupportProperties properties, TrackingService tracking) {
        this.limits = properties.limits();
        this.tracking = tracking;
    }

    DelayReport classify(OrderTimings order) {
        // An unpaid order is waiting for the customer, not for us.
        if (order.status() == OrderStatus.CANCELLED || order.paidAt() == null) {
            return DelayReport.ON_TIME;
        }
        return Stream.of(
                step(order, DelayCategory.RESTAURANT_PREPARATION_DELAY, Step.RESTAURANT_ACCEPTANCE,
                        order.paidAt(), order.acceptedAt(), limits.acceptance()),
                step(order, DelayCategory.RESTAURANT_PREPARATION_DELAY, Step.PREPARATION,
                        order.acceptedAt(), order.readyAt(), limits.preparation()),
                step(order, riderSearchCategory(order), Step.RIDER_SEARCH,
                        order.readyAt(), order.assignedAt(), limits.riderSearch()),
                step(order, DelayCategory.PICKUP_DELAY, Step.PICKUP,
                        order.assignedAt(), order.pickedUpAt(), limits.pickup()),
                step(order, DelayCategory.DELIVERY_DELAY, Step.DELIVERY,
                        order.pickedUpAt(), order.deliveredAt(),
                        tracking.travelTime(order.restaurant(), order.destination()).plus(limits.delivery())),
                // Only used when no single step is over its limit; see the ordering below.
                step(order, DelayCategory.UNKNOWN, null, order.paidAt(), order.deliveredAt(), limits.overall()))
                .filter(report -> report.late() && report.overrun().isPositive())
                .max(Comparator.comparing((DelayReport report) -> report.step() != null)
                        .thenComparing(DelayReport::overrun))
                .orElse(DelayReport.ON_TIME);
    }

    /** A step in progress is measured up to now; one that has not started is not late. */
    private static DelayReport step(OrderTimings order, DelayCategory category, Step step, Instant start,
            Instant end, Duration allowed) {
        if (start == null) {
            return DelayReport.ON_TIME;
        }
        return new DelayReport(category, step, Duration.between(start, end == null ? order.readAt() : end), allowed);
    }

    private static DelayCategory riderSearchCategory(OrderTimings order) {
        if (order.readyAt() == null) {
            return DelayCategory.UNKNOWN;
        }
        Instant end = order.assignedAt() == null ? order.readAt() : order.assignedAt();
        Duration withoutOffer = Duration.between(order.readyAt(), end).minus(order.offersOpen());
        if (order.offersOpen().compareTo(withoutOffer) >= 0) {
            return DelayCategory.RIDER_ACCEPTANCE_DELAY;
        }
        // Without an offer, either dispatch searched and found nobody, or it was not searching at all.
        return order.failedSearches() > 0 ? DelayCategory.RIDER_UNAVAILABLE : DelayCategory.SYSTEM_DELAY;
    }
}
