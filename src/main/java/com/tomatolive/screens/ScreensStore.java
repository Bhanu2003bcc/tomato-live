package com.tomatolive.screens;

import com.tomatolive.common.geo.Distances;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.screens.ScreensDtos.Item;
import com.tomatolive.screens.ScreensDtos.OfferView;
import com.tomatolive.screens.ScreensDtos.OrderView;
import com.tomatolive.screens.ScreensDtos.Place;
import com.tomatolive.screens.ScreensDtos.RestaurantEntry;
import com.tomatolive.screens.ScreensDtos.Step;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Reads what the web app shows. Like OrderTimingsStore it reads across modules' tables, and it never writes. */
@Repository
class ScreensStore {

    private static final int MAX_RESTAURANTS = 50;
    private static final int MAX_DISHES = 12;

    private static final String ORDER = """
            SELECT o.id, o.status, o.total, o.delivery_lat, o.delivery_lng, o.created_at, o.restaurant_id,
                   p.status AS payment_status, r.lat, r.lng, kitchen.name AS restaurant_name,
                   customer.name AS customer_name,
                   (SELECT rider.name FROM rider_assignments a JOIN users rider ON rider.id = a.rider_id
                    WHERE a.order_id = o.id ORDER BY a.created_at DESC LIMIT 1) AS rider_name,
                   (SELECT json_agg(json_build_object('name', i.name, 'quantity', i.quantity,
                        'unit_price', i.unit_price) ORDER BY i.name) FROM order_items i WHERE i.order_id = o.id) AS items,
                   (SELECT json_agg(json_build_object('status', h.to_status, 'changed_at', h.changed_at)
                        ORDER BY h.changed_at) FROM order_status_history h WHERE h.order_id = o.id) AS history,
                   %s AS visible
            FROM orders o
            JOIN payments p ON p.order_id = o.id
            JOIN restaurants r ON r.id = o.restaurant_id
            JOIN users kitchen ON kitchen.id = o.restaurant_id
            JOIN users customer ON customer.id = o.customer_id
            """;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    ScreensStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** @param visible whether the caller may see the order */
    record FoundOrder(OrderView order, boolean visible) {
    }

    record Waiting(long count, long longestSeconds) {
    }

    record RiderLoad(UUID id, String name, int active, int reserved, int capacity) {
    }

    /** The same rule as for GET /api/orders/{id}: an order belongs to its customer, restaurant and rider. */
    private static String visibleTo(CurrentUser caller) {
        return switch (caller.role()) {
            case CUSTOMER -> "o.customer_id = :caller";
            case RESTAURANT -> "o.restaurant_id = :caller";
            case RIDER -> """
                    o.id IN (SELECT order_id FROM rider_assignments
                        WHERE rider_id = :caller AND status IN ('ACTIVE', 'COMPLETED'))""";
            case ADMIN -> ":caller IS NOT NULL";
        };
    }

    Optional<FoundOrder> order(CurrentUser caller, UUID orderId) {
        return jdbc.sql(ORDER.formatted(visibleTo(caller)) + "WHERE o.id = :id")
                .param("caller", caller.id()).param("id", orderId).query(this::order).optional();
    }

    /** Newest first. Continues after the given order, so new orders arriving do not shift the pages. */
    List<OrderView> orders(CurrentUser caller, Collection<OrderStatus> statuses, Boolean paid, UUID after, int limit) {
        return jdbc.sql(ORDER.formatted("true") + "WHERE " + visibleTo(caller) + """
                 AND o.status IN (:statuses)
                 AND (CAST(:paid AS boolean) IS NULL OR (p.status = 'SUCCEEDED') = CAST(:paid AS boolean))
                 AND (CAST(:after AS uuid) IS NULL
                    OR (o.created_at, o.id) < (SELECT created_at, id FROM orders WHERE id = CAST(:after AS uuid)))
                ORDER BY o.created_at DESC, o.id DESC LIMIT :limit
                """).param("caller", caller.id()).param("statuses", statuses.stream().map(Enum::name).toList())
                .param("paid", paid).param("after", after).param("limit", limit).query(this::order).list().stream()
                .map(FoundOrder::order).toList();
    }

    /** Restaurants with a menu: the nearest first if a place is given, otherwise by name. */
    List<RestaurantEntry> restaurants(String text, GeoPoint near) {
        String order = near == null ? "u.name, r.id" : """
                power(r.lat - :lat, 2) + power((r.lng - :lng) * cos(radians(CAST(:lat AS double precision))), 2), r.id""";
        var query = jdbc.sql("""
                SELECT found.*, menu.* FROM (
                    SELECT r.id, u.name, r.lat, r.lng, row_number() OVER (ORDER BY\s""" + order + """
                ) AS place
                    FROM restaurants r JOIN users u ON u.id = r.id
                    WHERE u.status = 'ACTIVE' AND NOT u.is_evaluation AND EXISTS (
                        SELECT 1 FROM menu_items m WHERE m.restaurant_id = r.id AND m.removed_at IS NULL
                            AND (position(lower(:text) IN lower(u.name)) > 0
                                OR position(lower(:text) IN lower(m.name)) > 0))
                    ORDER BY place LIMIT :limit) found
                CROSS JOIN LATERAL (
                    SELECT (array_agg(m.name ORDER BY position(lower(:text) IN lower(m.name)) = 0, m.name, m.id))
                        [1 : :dishes] AS dishes, min(m.price) AS price_from
                    FROM menu_items m WHERE m.restaurant_id = found.id AND m.removed_at IS NULL) menu
                ORDER BY found.place
                """).param("text", text).param("limit", MAX_RESTAURANTS).param("dishes", MAX_DISHES);
        if (near != null) {
            query = query.param("lat", near.lat()).param("lng", near.lng());
        }
        return query.query((row, n) -> {
            GeoPoint location = point(row, "lat", "lng");
            return new RestaurantEntry(row.getObject("id", UUID.class), row.getString("name"), location,
                    near == null ? null : Distances.meters(near, location),
                    List.of((String[]) row.getArray("dishes").getArray()), row.getBigDecimal("price_from"));
        }).list();
    }

    Optional<Place> restaurant(UUID id) {
        return jdbc.sql("SELECT r.id, u.name, r.lat, r.lng FROM restaurants r JOIN users u ON u.id = r.id WHERE r.id = :id")
                .param("id", id).query((row, n) -> new Place(row.getObject("id", UUID.class), row.getString("name"),
                        point(row, "lat", "lng"))).optional();
    }

    /** secondsLeft is 0 for an offer that is no longer open. */
    Optional<OfferView> offer(UUID riderId, UUID offerId) {
        return jdbc.sql("""
                SELECT f.id, f.order_id, f.distance_meters, o.restaurant_id, u.name, r.lat, r.lng,
                       o.delivery_lat, o.delivery_lng,
                       (SELECT sum(quantity) FROM order_items WHERE order_id = o.id) AS item_count,
                       CASE WHEN f.status = 'PENDING'
                            THEN greatest(0, ceil(extract(epoch FROM f.expires_at - clock_timestamp()))) ELSE 0 END
                            AS seconds_left
                FROM rider_offers f JOIN orders o ON o.id = f.order_id JOIN restaurants r ON r.id = o.restaurant_id
                    JOIN users u ON u.id = r.id
                WHERE f.id = :offer AND f.rider_id = :rider
                """).param("offer", offerId).param("rider", riderId)
                .query((row, n) -> new OfferView(row.getObject("id", UUID.class),
                        row.getObject("order_id", UUID.class),
                        new Place(row.getObject("restaurant_id", UUID.class), row.getString("name"),
                                point(row, "lat", "lng")),
                        point(row, "delivery_lat", "delivery_lng"), row.getDouble("distance_meters"),
                        row.getInt("item_count"), row.getInt("seconds_left")))
                .optional();
    }

    Map<OrderStatus, Long> ordersByStatus(int hours) {
        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status, 0L);
        }
        jdbc.sql("""
                SELECT status, count(*) AS orders FROM orders
                WHERE created_at > now() - make_interval(hours => :hours) GROUP BY status
                """).param("hours", hours)
                .query(row -> {
                    counts.put(OrderStatus.valueOf(row.getString("status")), row.getLong("orders"));
                });
        return counts;
    }

    BigDecimal deliveredTotal(int hours) {
        return jdbc.sql("""
                SELECT coalesce(sum(total), 0) FROM orders
                WHERE created_at > now() - make_interval(hours => :hours) AND status = 'DELIVERED'
                """).param("hours", hours).query(BigDecimal.class).single();
    }

    Waiting waitingForRider() {
        return jdbc.sql("""
                SELECT count(*) AS orders, coalesce(max(extract(epoch FROM now() - o.updated_at)), 0) AS seconds
                FROM orders o WHERE o.status = 'READY' AND NOT EXISTS
                    (SELECT 1 FROM rider_assignments a WHERE a.order_id = o.id AND a.status = 'ACTIVE')
                """).query((row, n) -> new Waiting(row.getLong("orders"), row.getLong("seconds"))).single();
    }

    List<RiderLoad> riders(Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : jdbc.sql("""
                SELECT r.id, u.name, r.active, r.reserved, r.capacity FROM riders r JOIN users u ON u.id = r.id
                WHERE r.id IN (:ids) ORDER BY u.name, r.id
                """).param("ids", ids).query(RiderLoad.class).list();
    }

    private FoundOrder order(ResultSet row, int number) throws SQLException {
        return new FoundOrder(new OrderView(row.getObject("id", UUID.class),
                OrderStatus.valueOf(row.getString("status")), row.getString("payment_status"),
                row.getBigDecimal("total"), List.of(json.readValue(row.getString("items"), Item[].class)),
                new Place(row.getObject("restaurant_id", UUID.class), row.getString("restaurant_name"),
                        point(row, "lat", "lng")),
                row.getString("customer_name"), row.getString("rider_name"),
                point(row, "delivery_lat", "delivery_lng"),
                List.of(json.readValue(row.getString("history"), Step[].class)),
                row.getTimestamp("created_at").toInstant()), row.getBoolean("visible"));
    }

    private static GeoPoint point(ResultSet row, String lat, String lng) throws SQLException {
        return new GeoPoint(row.getDouble(lat), row.getDouble(lng));
    }
}
