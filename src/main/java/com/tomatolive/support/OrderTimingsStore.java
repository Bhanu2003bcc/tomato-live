package com.tomatolive.support;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.order.OrderStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads one order's story in a single statement, so all of it belongs to the same moment. This is the one
 * place that reads across modules' tables; it never writes.
 */
@Repository
class OrderTimingsStore {

    private static final String SELECT = """
            SELECT o.id, o.customer_id, o.status, o.total, o.delivery_lat, o.delivery_lng, o.created_at,
                   r.lat, r.lng, now() AS read_at, items.quantity, p.paid_at,
                   h.accepted_at, h.ready_at, h.picked_up_at, h.delivered_at, h.cancelled_at,
                   a.assigned_at, f.offers, f.open_seconds,
                   f.failed_searches + coalesce(d.attempts, 0) AS failed_searches
            FROM orders o
            JOIN restaurants r ON r.id = o.restaurant_id
            LEFT JOIN dispatch_retries d ON d.order_id = o.id
            LEFT JOIN LATERAL (SELECT updated_at AS paid_at FROM payments
                WHERE order_id = o.id AND status = 'SUCCEEDED') p ON true
            CROSS JOIN LATERAL (SELECT coalesce(sum(quantity), 0) AS quantity FROM order_items
                WHERE order_id = o.id) items
            CROSS JOIN LATERAL (SELECT
                    max(changed_at) FILTER (WHERE to_status = 'ACCEPTED')  AS accepted_at,
                    max(changed_at) FILTER (WHERE to_status = 'READY')     AS ready_at,
                    max(changed_at) FILTER (WHERE to_status = 'PICKED_UP') AS picked_up_at,
                    max(changed_at) FILTER (WHERE to_status = 'DELIVERED') AS delivered_at,
                    max(changed_at) FILTER (WHERE to_status = 'CANCELLED') AS cancelled_at
                FROM order_status_history WHERE order_id = o.id) h
            CROSS JOIN LATERAL (SELECT max(created_at) AS assigned_at FROM rider_assignments
                WHERE order_id = o.id) a
            CROSS JOIN LATERAL (SELECT count(*) AS offers, coalesce(sum(failed_searches), 0) AS failed_searches,
                    coalesce(sum(extract(epoch FROM coalesce(resolved_at, now()) - created_at)), 0) AS open_seconds
                FROM rider_offers WHERE order_id = o.id) f
            """;
    private static final int FETCH_SIZE = 1000;

    private final JdbcClient jdbc;

    OrderTimingsStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<OrderTimings> find(UUID orderId) {
        return jdbc.sql(SELECT + "WHERE o.id = :id").param("id", orderId).query(OrderTimingsStore::map).optional();
    }

    /** Hands over orders one at a time, so a busy day does not have to fit in memory. */
    @Transactional(readOnly = true)
    public void forEachPlacedSince(Instant since, Consumer<OrderTimings> consumer) {
        try (Stream<OrderTimings> orders = jdbc.sql(SELECT + "WHERE o.created_at >= :since AND o.status <> 'CANCELLED'")
                .param("since", Timestamp.from(since)).withFetchSize(FETCH_SIZE)
                .query(OrderTimingsStore::map).stream()) {
            orders.forEach(consumer);
        }
    }

    private static OrderTimings map(ResultSet row, int number) throws SQLException {
        return new OrderTimings(row.getObject("id", UUID.class), row.getObject("customer_id", UUID.class),
                OrderStatus.valueOf(row.getString("status")), row.getBigDecimal("total"), row.getInt("quantity"),
                new GeoPoint(row.getDouble("lat"), row.getDouble("lng")),
                new GeoPoint(row.getDouble("delivery_lat"), row.getDouble("delivery_lng")),
                time(row, "read_at"), time(row, "created_at"), time(row, "paid_at"), time(row, "accepted_at"),
                time(row, "ready_at"), time(row, "assigned_at"), time(row, "picked_up_at"),
                time(row, "delivered_at"), time(row, "cancelled_at"), row.getInt("offers"),
                Duration.ofMillis(Math.round(row.getDouble("open_seconds") * 1000)), row.getInt("failed_searches"));
    }

    private static Instant time(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
