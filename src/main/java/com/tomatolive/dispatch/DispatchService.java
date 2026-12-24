package com.tomatolive.dispatch;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.dispatch.DispatchStore.Offer;
import com.tomatolive.infrastructure.outbox.Outbox;
import com.tomatolive.order.OrderAccess;
import com.tomatolive.order.OrderDispatch;
import com.tomatolive.order.OrderLocks;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.rider.RiderLocations;
import com.tomatolive.rider.RiderLocations.NearbyRider;
import com.tomatolive.user.Role;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Finds a rider for each READY order, one offer at a time.
 *
 * <p>Every change locks the order row first and then touches at most one rider row. That fixed order
 * makes competing changes to one order take turns, and rules out deadlocks.
 */
@Service
class DispatchService implements OrderDispatch {

    private static final Logger log = LoggerFactory.getLogger(DispatchService.class);

    private final DispatchStore store;
    private final OrderLocks orderLocks;
    private final OrderAccess orders;
    private final RestaurantService restaurants;
    private final RiderLocations locations;
    private final Outbox outbox;
    private final TransactionTemplate transactions;
    private final DispatchProperties properties;

    DispatchService(DispatchStore store, OrderLocks orderLocks, OrderAccess orders, RestaurantService restaurants,
            RiderLocations locations, Outbox outbox, TransactionTemplate transactions, DispatchProperties properties) {
        this.store = store;
        this.orderLocks = orderLocks;
        this.orders = orders;
        this.restaurants = restaurants;
        this.locations = locations;
        this.outbox = outbox;
        this.transactions = transactions;
        this.properties = properties;
    }

    /** Safe to call any number of times: it does nothing unless the order still needs an offer. */
    void dispatch(UUID orderId) {
        // Redis is read before the transaction, so no lock is held during a network call. The result may be
        // slightly old, which can only affect who is nearest, never correctness.
        List<NearbyRider> candidates = findCandidates(orderId);
        transactions.executeWithoutResult(status -> offerToNearest(orderId, candidates));
    }

    private List<NearbyRider> findCandidates(UUID orderId) {
        try {
            return locations.nearby(
                    restaurants.location(orders.restaurantOf(orderId)), properties.radiusMeters());
        } catch (DataAccessException e) {
            log.warn("Rider locations are unavailable; order {} will be retried: {}", orderId, e.toString());
            return List.of();
        }
    }

    private void offerToNearest(UUID orderId, List<NearbyRider> candidates) {
        OrderStatus status = orderLocks.lock(orderId).orElse(null);
        if (status != OrderStatus.READY || store.hasPendingOfferOrRider(orderId)) {
            store.clearRetry(orderId);
            return;
        }
        Set<UUID> coolingDown = store.ridersCoolingDown(orderId, properties.offerCooldown());
        for (NearbyRider rider : candidates) {
            if (!coolingDown.contains(rider.riderId()) && store.reserve(rider.riderId())) {
                UUID offerId = store.createOffer(
                        orderId, rider.riderId(), rider.distanceMeters(), properties.offerTtl());
                store.clearRetry(orderId);
                publish("RiderOfferCreated", new Offer(offerId, orderId, rider.riderId()));
                return;
            }
        }
        store.scheduleRetry(orderId, properties.retryMax());
    }

    /** One query without a transaction: riders ask every few seconds, and a commit would double the trips. */
    public List<Offer> openOffers(CurrentUser caller, UUID riderId) {
        caller.requireSelf(Role.RIDER, riderId);
        return store.openOffers(riderId);
    }

    @Transactional
    public Offer accept(CurrentUser caller, UUID riderId, UUID offerId) {
        Offer offer = answer(caller, riderId, offerId, "ACCEPTED");
        store.turnReservationIntoAssignment(offer);
        publish("RiderAssigned", offer);
        return offer;
    }

    @Transactional
    public Offer reject(CurrentUser caller, UUID riderId, UUID offerId) {
        Offer offer = answer(caller, riderId, offerId, "REJECTED");
        store.releaseReservation(riderId);
        publish("RiderOfferRejected", offer);
        requestDispatch(offer.orderId());
        return offer;
    }

    private Offer answer(CurrentUser caller, UUID riderId, UUID offerId, String newStatus) {
        caller.requireSelf(Role.RIDER, riderId);
        Offer offer = store.findOffer(offerId).filter(o -> o.riderId().equals(riderId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Offer not found"));
        orderLocks.lock(offer.orderId());
        if (!store.answer(offerId, newStatus)) {
            throw new ApiException(ErrorCode.OFFER_UNAVAILABLE, "The offer has expired or was already answered");
        }
        return offer;
    }

    /** False if the rider answered, or the order was cancelled, just before. */
    boolean expire(Offer offer) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            orderLocks.lock(offer.orderId());
            if (!store.expire(offer.id())) {
                return false;
            }
            store.releaseReservation(offer.riderId());
            publish("RiderOfferExpired", offer);
            requestDispatch(offer.orderId());
            return true;
        }));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAssignedTo(UUID orderId, UUID riderId) {
        return store.isAssigned(orderId, riderId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onDelivered(UUID orderId) {
        store.endAssignment(orderId, "COMPLETED");
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCancelled(UUID orderId) {
        store.cancelPendingOffer(orderId).ifPresent(store::releaseReservation);
        store.endAssignment(orderId, "CANCELLED");
        store.clearRetry(orderId);
    }

    /** Must run in the transaction that made another attempt necessary. */
    void requestDispatch(UUID orderId) {
        outbox.append(DispatchMessaging.REQUESTED, orderId, Map.of("order_id", orderId));
    }

    private void publish(String eventType, Offer offer) {
        outbox.append(eventType, offer.orderId(), Map.of(
                "order_id", offer.orderId(), "offer_id", offer.id(), "rider_id", offer.riderId()));
    }
}
