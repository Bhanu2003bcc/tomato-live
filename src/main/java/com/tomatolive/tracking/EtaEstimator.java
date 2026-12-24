package com.tomatolive.tracking;

import com.tomatolive.common.geo.Distances;
import com.tomatolive.common.geo.GeoPoint;
import org.springframework.stereotype.Component;

/**
 * Distance divided by an assumed average speed. Using a fixed speed keeps the estimate steady when a rider
 * stops at a light; using their measured speed would make it infinite.
 */
@Component
class EtaEstimator {

    private static final double SECONDS_PER_HOUR = 3600;
    private static final double METERS_PER_KM = 1000;

    private final TrackingProperties properties;

    EtaEstimator(TrackingProperties properties) {
        this.properties = properties;
    }

    /** Before pickup the rider still has to go by way of the restaurant. */
    long seconds(GeoPoint rider, GeoPoint restaurant, GeoPoint customer, boolean pickedUp) {
        double meters = pickedUp ? Distances.meters(rider, customer)
                : Distances.meters(rider, restaurant) + Distances.meters(restaurant, customer);
        double metersPerSecond = properties.averageSpeedKmh() * METERS_PER_KM / SECONDS_PER_HOUR;
        return Math.round(meters * properties.roadFactor() / metersPerSecond);
    }
}
