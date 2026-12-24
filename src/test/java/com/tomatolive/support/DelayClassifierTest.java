package com.tomatolive.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.support.DelayReport.DelayCategory;
import com.tomatolive.support.DelayReport.Step;
import com.tomatolive.support.SupportProperties.Limits;
import com.tomatolive.tracking.TrackingService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Limits: accept 10, prepare 30, find a rider 5, collect 15, ride 20 + 10, everything 60 minutes. */
class DelayClassifierTest {

    private static final Instant PAID = Instant.parse("2026-12-24T12:00:00Z");

    private final TrackingService tracking = mock(TrackingService.class);
    private final DelayClassifier classifier = new DelayClassifier(new SupportProperties("", "m", Duration.ofSeconds(1),
            new Limits(min(10), min(30), min(5), min(15), min(10), min(60))), tracking);

    DelayClassifierTest() {
        when(tracking.travelTime(any(), any())).thenReturn(min(20));
    }

    /** Times are minutes since payment; an empty one has not happened. */
    @ParameterizedTest(name = "{0} at {1}: {7} {8}")
    @CsvSource({
            // status, now, accepted, ready, assigned, picked up, delivered, category, step
            "PLACED,    10, , , , , , , ",
            "PLACED,    11, , , , , , RESTAURANT_PREPARATION_DELAY, RESTAURANT_ACCEPTANCE",
            "ACCEPTED,  35, 5, , , , , , ",
            "ACCEPTED,  36, 5, , , , , RESTAURANT_PREPARATION_DELAY, PREPARATION",
            "READY,     25, 5, 20, , , , , ",
            "READY,     41, 5, 20, 25, , , PICKUP_DELAY, PICKUP",
            "PICKED_UP, 60, 5, 20, 22, 30, , , ",
            "PICKED_UP, 61, 5, 20, 22, 30, , DELIVERY_DELAY, DELIVERY",
            "DELIVERED, 999, 5, 20, 22, 30, 50, , ",
            "DELIVERED, 999, 5, 20, 22, 30, 65, DELIVERY_DELAY, DELIVERY",
            // Every step is inside its limit, but together they took too long.
            "DELIVERED, 999, 9, 38, 42, 56, 80, UNKNOWN, ",
            // Two slow steps: the one furthest over its limit wins, although it was not the last.
            "DELIVERED, 999, 5, 60, 62, 80, 90, RESTAURANT_PREPARATION_DELAY, PREPARATION",
    })
    void namesTheSlowestStep(OrderStatus status, int now, Integer accepted, Integer ready, Integer assigned,
            Integer pickedUp, Integer delivered, DelayCategory category, Step step) {
        DelayReport report = classifier.classify(order(status, PAID, now, accepted, ready, assigned, pickedUp,
                delivered, 0, 0));

        assertThat(report.category()).isEqualTo(category);
        assertThat(report.step()).isEqualTo(step);
    }

    @ParameterizedTest(name = "offers open {0} of 20 minutes, {1} failed searches: {2}")
    @CsvSource({"0, 3, RIDER_UNAVAILABLE", "0, 0, SYSTEM_DELAY", "12, 3, RIDER_ACCEPTANCE_DELAY",
            "10, 0, RIDER_ACCEPTANCE_DELAY", "8, 1, RIDER_UNAVAILABLE"})
    void tellsApartWhyNoRiderCame(int offersOpen, int failedSearches, DelayCategory category) {
        DelayReport waiting = classifier.classify(
                order(OrderStatus.READY, PAID, 40, 5, 20, null, null, null, offersOpen, failedSearches));
        DelayReport afterwards = classifier.classify(
                order(OrderStatus.READY, PAID, 41, 5, 20, 40, null, null, offersOpen, failedSearches));

        assertThat(waiting.category()).isEqualTo(category);
        assertThat(waiting.taken()).isEqualTo(min(20));
        assertThat(waiting.allowed()).isEqualTo(min(5));
        assertThat(afterwards).isEqualTo(waiting);
    }

    @Test
    void unpaidAndCancelledOrdersAreNotLate() {
        assertThat(classifier.classify(order(OrderStatus.PLACED, null, 500, null, null, null, null, null, 0, 0)).late())
                .isFalse();
        assertThat(classifier.classify(order(OrderStatus.CANCELLED, PAID, 500, 5, 20, null, null, null, 0, 9)).late())
                .isFalse();
    }

    private static OrderTimings order(OrderStatus status, Instant paid, int now, Integer accepted, Integer ready,
            Integer assigned, Integer pickedUp, Integer delivered, int offersOpen, int failedSearches) {
        GeoPoint place = new GeoPoint(28.6, 77.2);
        return new OrderTimings(UUID.randomUUID(), UUID.randomUUID(), status, BigDecimal.TEN, 1, place, place,
                at(now), PAID, paid, at(accepted), at(ready), at(assigned), at(pickedUp), at(delivered), null,
                offersOpen > 0 ? 1 : 0, min(offersOpen), failedSearches);
    }

    private static Instant at(Integer minutes) {
        return minutes == null ? null : PAID.plus(min(minutes));
    }

    private static Duration min(int minutes) {
        return Duration.ofMinutes(minutes);
    }
}
