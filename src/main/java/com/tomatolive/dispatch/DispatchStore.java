package com.tomatolive.dispatch;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * All SQL for offers, assignments and rider capacity. Callers hold the order's lock. Every change is a
 * conditional update whose row count says whether it happened, and time always comes from PostgreSQL.
 */
@Repository
class DispatchStore {

    private final JdbcClient jdbc;

    DispatchStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Offer(UUID id, UUID orderId, UUID riderId) {
    }

    boolean hasPendingOfferOrRider(UUID orderId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM rider_offers WHERE order_id = :order AND status = 'PENDING')
                    OR EXISTS (SELECT 1 FROM rider_assignments WHERE order_id = :order AND status = 'ACTIVE')
                """).param("order", orderId).query(Boolean.class).single();
    }

    /** Riders who were offered this order recently and did not take it. */
    Set<UUID> ridersCoolingDown(UUID orderId, Duration cooldown) {
        return jdbc.sql("""
                SELECT rider_id FROM rider_offers WHERE order_id = :order
                    AND resolved_at > clock_timestamp() - make_interval(secs => :seconds)
                """).param("order", orderId).param("seconds", (double) cooldown.toSeconds())
                .query(UUID.class).list().stream().collect(Collectors.toSet());
    }

    /** Takes one free slot. The check and the change are one statement, so two workers cannot share a slot. */
    boolean reserve(UUID riderId) {
        return jdbc.sql("UPDATE riders SET reserved = reserved + 1 WHERE id = :rider AND active + reserved < capacity")
                .param("rider", riderId).update() == 1;
    }

    UUID createOffer(UUID orderId, UUID riderId, double distanceMeters, Duration ttl) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO rider_offers
                    (id, order_id, rider_id, status, distance_meters, created_at, expires_at, failed_searches)
                SELECT :id, :order, :rider, 'PENDING', :distance, t.now, t.now + make_interval(secs => :seconds),
                    coalesce((SELECT attempts FROM dispatch_retries WHERE order_id = :order), 0)
                FROM (SELECT clock_timestamp() AS now) t
                """).param("id", id).param("order", orderId).param("rider", riderId)
                .param("distance", distanceMeters).param("seconds", (double) ttl.toSeconds()).update();
        return id;
    }

    Optional<Offer> findOffer(UUID offerId) {
        return jdbc.sql("SELECT id, order_id, rider_id FROM rider_offers WHERE id = :id")
                .param("id", offerId).query(Offer.class).optional();
    }

    List<Offer> openOffers(UUID riderId) {
        return jdbc.sql("""
                SELECT id, order_id, rider_id FROM rider_offers
                WHERE rider_id = :rider AND status = 'PENDING' AND expires_at > clock_timestamp()
                ORDER BY created_at
                """).param("rider", riderId).query(Offer.class).list();
    }

    List<Offer> expiredOffers(int limit) {
        return jdbc.sql("""
                SELECT id, order_id, rider_id FROM rider_offers
                WHERE status = 'PENDING' AND expires_at <= clock_timestamp() ORDER BY expires_at LIMIT :limit
                """).param("limit", limit).query(Offer.class).list();
    }

    /** Moves a live offer to ACCEPTED or REJECTED. False if it was resolved already or is out of time. */
    boolean answer(UUID offerId, String newStatus) {
        return jdbc.sql("""
                UPDATE rider_offers SET status = :status, resolved_at = clock_timestamp()
                WHERE id = :id AND status = 'PENDING' AND expires_at > clock_timestamp()
                """).param("id", offerId).param("status", newStatus).update() == 1;
    }

    /** The exact opposite time condition of answer(), so an offer can never be both accepted and expired. */
    boolean expire(UUID offerId) {
        return jdbc.sql("""
                UPDATE rider_offers SET status = 'EXPIRED', resolved_at = clock_timestamp()
                WHERE id = :id AND status = 'PENDING' AND expires_at <= clock_timestamp()
                """).param("id", offerId).update() == 1;
    }

    /** Returns the rider whose pending offer was withdrawn, if there was one. */
    Optional<UUID> cancelPendingOffer(UUID orderId) {
        return jdbc.sql("""
                UPDATE rider_offers SET status = 'CANCELLED', resolved_at = clock_timestamp()
                WHERE order_id = :order AND status = 'PENDING' RETURNING rider_id
                """).param("order", orderId).query(UUID.class).optional();
    }

    void releaseReservation(UUID riderId) {
        requireOne(jdbc.sql("UPDATE riders SET reserved = reserved - 1 WHERE id = :rider")
                .param("rider", riderId).update());
    }

    void turnReservationIntoAssignment(Offer offer) {
        requireOne(jdbc.sql("UPDATE riders SET reserved = reserved - 1, active = active + 1 WHERE id = :rider")
                .param("rider", offer.riderId()).update());
        jdbc.sql("""
                INSERT INTO rider_assignments (id, order_id, rider_id, offer_id, status, created_at)
                VALUES (:id, :order, :rider, :offer, 'ACTIVE', clock_timestamp())
                """).param("id", UUID.randomUUID()).param("order", offer.orderId())
                .param("rider", offer.riderId()).param("offer", offer.id()).update();
    }

    /** Ends the active assignment and frees its slot. Does nothing if there is none. */
    void endAssignment(UUID orderId, String newStatus) {
        jdbc.sql("""
                UPDATE rider_assignments SET status = :status, ended_at = clock_timestamp()
                WHERE order_id = :order AND status = 'ACTIVE' RETURNING rider_id
                """).param("order", orderId).param("status", newStatus).query(UUID.class).optional()
                .ifPresent(rider -> requireOne(jdbc.sql("UPDATE riders SET active = active - 1 WHERE id = :rider")
                        .param("rider", rider).update()));
    }

    boolean isAssigned(UUID orderId, UUID riderId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM rider_assignments
                    WHERE order_id = :order AND rider_id = :rider AND status IN ('ACTIVE', 'COMPLETED'))
                """).param("order", orderId).param("rider", riderId).query(Boolean.class).single();
    }

    Optional<UUID> activeRider(UUID orderId) {
        return jdbc.sql("SELECT rider_id FROM rider_assignments WHERE order_id = :order AND status = 'ACTIVE'")
                .param("order", orderId).query(UUID.class).optional();
    }

    /** Waits 1, 2, 4... seconds, up to the maximum. */
    void scheduleRetry(UUID orderId, Duration max) {
        jdbc.sql("""
                INSERT INTO dispatch_retries (order_id, attempts, next_attempt_at)
                VALUES (:order, 1, clock_timestamp() + interval '1 second')
                ON CONFLICT (order_id) DO UPDATE SET attempts = dispatch_retries.attempts + 1,
                    next_attempt_at = clock_timestamp()
                        + make_interval(secs => least(:max, power(2, least(dispatch_retries.attempts, 20))))
                """).param("order", orderId).param("max", (double) max.toSeconds()).update();
    }

    void clearRetry(UUID orderId) {
        jdbc.sql("DELETE FROM dispatch_retries WHERE order_id = :order").param("order", orderId).update();
    }

    /** Takes due retries and pushes them 30 seconds ahead, so a lost request is simply tried again. */
    List<UUID> claimDueRetries(int limit) {
        return jdbc.sql("""
                UPDATE dispatch_retries SET next_attempt_at = clock_timestamp() + interval '30 seconds'
                WHERE order_id IN (SELECT order_id FROM dispatch_retries WHERE next_attempt_at <= clock_timestamp()
                    ORDER BY next_attempt_at LIMIT :limit FOR UPDATE SKIP LOCKED)
                RETURNING order_id
                """).param("limit", limit).query(UUID.class).list();
    }

    /** READY orders that nothing is working on, for example because their message was dead-lettered. */
    List<UUID> adoptForgottenOrders(Duration readyFor) {
        return jdbc.sql("""
                INSERT INTO dispatch_retries (order_id, attempts, next_attempt_at)
                SELECT o.id, 0, clock_timestamp() FROM orders o
                WHERE o.status = 'READY' AND o.updated_at < clock_timestamp() - make_interval(secs => :seconds)
                    AND NOT EXISTS (SELECT 1 FROM dispatch_retries r WHERE r.order_id = o.id)
                    AND NOT EXISTS (SELECT 1 FROM rider_offers f WHERE f.order_id = o.id AND f.status = 'PENDING')
                    AND NOT EXISTS (SELECT 1 FROM rider_assignments a WHERE a.order_id = o.id AND a.status = 'ACTIVE')
                ON CONFLICT DO NOTHING RETURNING order_id
                """).param("seconds", (double) readyFor.toSeconds()).query(UUID.class).list();
    }

    /** Riders whose counters disagree with their offers and assignments. Should always be empty. */
    List<UUID> ridersWithWrongCounters() {
        return jdbc.sql("""
                SELECT r.id FROM riders r
                WHERE r.reserved <> (SELECT count(*) FROM rider_offers o WHERE o.rider_id = r.id AND o.status = 'PENDING')
                   OR r.active <> (SELECT count(*) FROM rider_assignments a WHERE a.rider_id = r.id AND a.status = 'ACTIVE')
                """).query(UUID.class).list();
    }

    private static void requireOne(int rows) {
        if (rows != 1) {
            throw new IllegalStateException("Rider capacity update affected " + rows + " rows");
        }
    }
}
