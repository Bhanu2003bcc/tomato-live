package com.tomatolive.common.geo;

public final class Distances {

    private static final double EARTH_RADIUS_METERS = 6_371_000;

    private Distances() {
    }

    /** Straight-line distance over the Earth's surface (haversine formula). */
    public static double meters(GeoPoint a, GeoPoint b) {
        double lat1 = Math.toRadians(a.lat());
        double lat2 = Math.toRadians(b.lat());
        double sinLat = Math.sin((lat2 - lat1) / 2);
        double sinLng = Math.sin(Math.toRadians(b.lng() - a.lng()) / 2);
        double h = sinLat * sinLat + Math.cos(lat1) * Math.cos(lat2) * sinLng * sinLng;
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
