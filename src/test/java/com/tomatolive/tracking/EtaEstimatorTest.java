package com.tomatolive.tracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.tomatolive.common.geo.Distances;
import com.tomatolive.common.geo.GeoPoint;
import org.junit.jupiter.api.Test;

class EtaEstimatorTest {

    /** 36 km/h is 10 metres per second. */
    private final EtaEstimator estimator = new EtaEstimator(new TrackingProperties(36, 1.5, 10));
    private final GeoPoint restaurant = new GeoPoint(0.0, 0.0);
    private final GeoPoint customer = new GeoPoint(0.0, 0.01);
    private final GeoPoint rider = new GeoPoint(0.01, 0.0);

    @Test
    void measuresKnownDistances() {
        // Delhi to Mumbai is about 1,150 km in a straight line.
        assertThat(Distances.meters(new GeoPoint(28.6139, 77.2090), new GeoPoint(19.0760, 72.8777)))
                .isCloseTo(1_150_000, within(10_000.0));
        assertThat(Distances.meters(rider, rider)).isZero();
        assertThat(Distances.meters(new GeoPoint(0.0, 179.999), new GeoPoint(0.0, -179.999)))
                .isCloseTo(222, within(1.0));
    }

    @Test
    void goesByWayOfTheRestaurantUntilPickup() {
        // Each leg is 1,112 m: 1,112 x 1.5 / 10 = 167 s.
        assertThat(estimator.seconds(rider, restaurant, customer, false)).isCloseTo(334, within(1L));
        assertThat(estimator.seconds(restaurant, restaurant, customer, true)).isCloseTo(167, within(1L));
        assertThat(estimator.seconds(customer, restaurant, customer, true)).isZero();
    }

    @Test
    void aStationaryRiderKeepsTheSameEstimate() {
        assertThat(estimator.seconds(rider, restaurant, customer, true))
                .isEqualTo(estimator.seconds(rider, restaurant, customer, true)).isPositive();
    }
}
