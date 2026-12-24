package com.tomatolive.tracking;

import com.tomatolive.order.OrderStatus;
import java.time.Instant;
import java.util.UUID;

/** Everything a customer may know about a delivery right now. Unknown values are null, never guessed. */
public record TrackingView(UUID orderId, OrderStatus status, Location location, Eta eta) {

    /** @param stale true when the rider has been silent for 60 seconds, so this is only a last known place */
    public record Location(double lat, double lng, Instant recordedAt, boolean stale) {
    }

    /** Exactly one of the two values is present. The number is an estimate, not a promise. */
    public record Eta(Long etaSeconds, EtaUnavailable unavailableReason) {

        static Eta of(long seconds) {
            return new Eta(seconds, null);
        }

        static Eta unavailable(EtaUnavailable reason) {
            return new Eta(null, reason);
        }
    }

    public enum EtaUnavailable {
        NO_RIDER_ASSIGNED, RIDER_LOCATION_UNKNOWN, RIDER_LOCATION_STALE, ORDER_FINISHED
    }
}
