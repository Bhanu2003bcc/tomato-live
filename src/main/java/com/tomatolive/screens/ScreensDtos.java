package com.tomatolive.screens;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.order.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class ScreensDtos {

    private ScreensDtos() {
    }

    record RestaurantsResponse(List<RestaurantEntry> restaurants) {
    }

    record RestaurantEntry(UUID id, @Schema(example = "Spice Kitchen") String name, GeoPoint location,
            @Schema(example = "850.0", description = "Null unless lat and lng were sent") Double distanceMeters,
            @Schema(example = "[\"Masala dosa\"]", description = "At most 12. Dishes that match `q` come first")
            List<String> dishes,
            @Schema(example = "150.00", description = "The lowest price on the menu") BigDecimal priceFrom) {
    }

    record OrdersResponse(List<OrderView> orders,
            @Schema(description = "Send as `after` for the next page. Null on the last page") UUID next) {
    }

    record OrderView(UUID id, @Schema(example = "PLACED") OrderStatus status,
            @Schema(example = "PENDING", description = "PENDING, SUCCEEDED, FAILED or REFUNDED") String paymentStatus,
            @Schema(example = "300.00") BigDecimal total, List<Item> items, Place restaurant,
            @Schema(example = "Asha") String customerName,
            @Schema(example = "Ravi", description = "Null until a rider accepts") String riderName,
            GeoPoint deliveryLocation, List<Step> history, Instant createdAt) {
    }

    record Item(@Schema(example = "Masala dosa") String name, @Schema(example = "2") int quantity,
            @Schema(example = "150.00") BigDecimal unitPrice) {
    }

    record Place(UUID id, @Schema(example = "Spice Kitchen") String name, GeoPoint location) {
    }

    record Step(@Schema(example = "PLACED") OrderStatus status, Instant changedAt) {
    }

    record OfferView(UUID offerId, UUID orderId, Place restaurant, GeoPoint deliveryLocation,
            @Schema(example = "1200.0", description = "From the rider to the restaurant when the offer was made")
            double pickupDistanceMeters,
            @Schema(example = "3") int itemCount, @Schema(example = "24") int secondsLeft) {
    }

    /** @param ridersOnline null while Redis is unreachable */
    record OverviewResponse(Instant since,
            @Schema(example = "{\"PLACED\": 4, \"DELIVERED\": 31}", description = "Orders placed since then")
            Map<OrderStatus, Long> orders,
            @Schema(example = "8450.00") BigDecimal deliveredTotal,
            @Schema(example = "2", description = "READY orders without a rider, of any age") long waitingForRider,
            @Schema(example = "95") long longestWaitSeconds, @Schema(example = "12") Long ridersOnline) {
    }

    record RidersResponse(List<RiderEntry> riders) {
    }

    record RiderEntry(UUID id, @Schema(example = "Ravi") String name, @Schema(example = "true") boolean online,
            Instant lastSeenAt, GeoPoint location, @Schema(example = "1", description = "Deliveries under way")
            int active, @Schema(example = "0", description = "Open offers") int reserved,
            @Schema(example = "2") int capacity) {
    }
}
