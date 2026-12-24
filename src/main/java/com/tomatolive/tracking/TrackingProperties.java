package com.tomatolive.tracking;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param averageSpeedKmh   assumed riding speed, including stops
 * @param roadFactor        how much longer roads are than a straight line
 * @param maxStreamsPerOrder open streams allowed for one order on one server
 */
@ConfigurationProperties("tomato.tracking")
record TrackingProperties(double averageSpeedKmh, double roadFactor, int maxStreamsPerOrder) {
}
