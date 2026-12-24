package com.tomatolive.tracking;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.dispatch.RiderAssignments;
import com.tomatolive.order.OrderAccess;
import com.tomatolive.order.OrderAccess.OrderFacts;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.rider.RiderLocations;
import com.tomatolive.rider.RiderLocations.LastLocation;
import com.tomatolive.tracking.TrackingView.Eta;
import com.tomatolive.tracking.TrackingView.EtaUnavailable;
import com.tomatolive.tracking.TrackingView.Location;
import com.tomatolive.user.Role;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Works out where an order is, from recorded facts only. */
@Service
public class TrackingService {

    private static final Logger log = LoggerFactory.getLogger(TrackingService.class);

    private final OrderAccess orders;
    private final RiderAssignments assignments;
    private final RestaurantService restaurants;
    private final RiderLocations locations;
    private final EtaEstimator estimator;

    TrackingService(OrderAccess orders, RiderAssignments assignments, RestaurantService restaurants,
            RiderLocations locations, EtaEstimator estimator) {
        this.orders = orders;
        this.assignments = assignments;
        this.restaurants = restaurants;
        this.locations = locations;
        this.estimator = estimator;
    }

    /** Slowly changing facts, from PostgreSQL. riderId is null unless a delivery is under way. */
    record Route(OrderFacts order, GeoPoint restaurant, UUID riderId) {
    }

    /** Only the customer who placed the order, or an admin, may follow it. */
    void requireAccess(CurrentUser caller, UUID orderId) {
        OrderFacts order = orders.facts(orderId);
        if (caller.role() != Role.ADMIN) {
            caller.requireSelf(Role.CUSTOMER, order.customerId());
        }
    }

    public TrackingView current(CurrentUser caller, UUID orderId) {
        requireAccess(caller, orderId);
        return view(route(orderId));
    }

    /** Estimated riding time between two places, with the same assumptions as the ETA. */
    public Duration travelTime(GeoPoint from, GeoPoint to) {
        return Duration.ofSeconds(estimator.seconds(from, from, to, true));
    }

    Route route(UUID orderId) {
        OrderFacts order = orders.facts(orderId);
        return new Route(order, restaurants.location(order.restaurantId()),
                assignments.activeRider(orderId).orElse(null));
    }

    TrackingView view(Route route) {
        OrderStatus status = route.order().status();
        LastLocation last = route.riderId() == null ? null : find(route.riderId()).orElse(null);
        Location location = last == null ? null
                : new Location(last.point().lat(), last.point().lng(), last.seenAt(), !last.online());
        return new TrackingView(route.order().id(), status, location, eta(route, last));
    }

    private Eta eta(Route route, LastLocation last) {
        if (route.order().status().isFinal()) {
            return Eta.unavailable(EtaUnavailable.ORDER_FINISHED);
        }
        if (route.riderId() == null) {
            return Eta.unavailable(EtaUnavailable.NO_RIDER_ASSIGNED);
        }
        if (last == null) {
            return Eta.unavailable(EtaUnavailable.RIDER_LOCATION_UNKNOWN);
        }
        if (!last.online()) {
            return Eta.unavailable(EtaUnavailable.RIDER_LOCATION_STALE);
        }
        return Eta.of(estimator.seconds(last.point(), route.restaurant(), route.order().deliveryLocation(),
                route.order().status() == OrderStatus.PICKED_UP));
    }

    private Optional<LastLocation> find(UUID riderId) {
        try {
            return locations.find(riderId);
        } catch (DataAccessException e) {
            // Status updates must keep flowing while Redis is down.
            log.warn("Rider location is unavailable: {}", e.toString());
            return Optional.empty();
        }
    }
}
