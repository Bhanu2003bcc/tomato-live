package com.tomatolive.order;

import com.tomatolive.common.geo.GeoPoint;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

/** The create-order body is our proposal (decision D-06); the brief fixes only id, status and total. */
final class OrderDtos {

    private OrderDtos() {
    }

    record CreateOrderRequest(
            @NotNull UUID restaurantId,
            @NotEmpty @Size(max = 50) List<@NotNull @Valid Line> items,
            @NotNull @Valid GeoPoint deliveryLocation) {

        record Line(
                @Schema(description = "From GET /api/v1/restaurants/{id}/menu") @NotNull UUID menuItemId,
                @Schema(example = "2") @NotNull @Min(1) @Max(100) Integer quantity) {
        }

        /** Quantity per menu item, with repeated lines added together. */
        SortedMap<UUID, Integer> quantities() {
            SortedMap<UUID, Integer> quantities = new TreeMap<>();
            items.forEach(line -> quantities.merge(line.menuItemId(), line.quantity(), Integer::sum));
            return quantities;
        }

        /** Equal for requests that mean the same order, whatever their JSON formatting or line order. */
        String fingerprint() {
            String canonical = restaurantId + "|" + quantities() + "|"
                    + deliveryLocation.lat() + "," + deliveryLocation.lng();
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(canonical.getBytes(StandardCharsets.UTF_8)));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    record StatusRequest(@Schema(example = "ACCEPTED") @NotNull OrderStatus status) {
    }

    record OrderResponse(UUID id, @Schema(example = "PLACED") OrderStatus status,
            @Schema(example = "300.00", description = "Calculated from menu prices") BigDecimal total,
            UUID customerId, UUID restaurantId, List<Item> items, GeoPoint deliveryLocation, Instant createdAt,
            Instant updatedAt) {

        record Item(UUID menuItemId, @Schema(example = "Masala dosa") String name,
                @Schema(example = "150.00") BigDecimal unitPrice, @Schema(example = "2") int quantity) {
        }

        static OrderResponse of(Order order, List<OrderItem> items) {
            return new OrderResponse(order.getId(), order.getStatus(), order.getTotal(),
                    order.getCustomerId(), order.getRestaurantId(),
                    items.stream().map(i -> new Item(
                            i.getMenuItemId(), i.getName(), i.getUnitPrice(), i.getQuantity())).toList(),
                    order.getDeliveryLocation(), order.getCreatedAt(), order.getUpdatedAt());
        }
    }

    /** created is false when an earlier order was returned for a repeated idempotency key. */
    record CreateResult(OrderResponse order, boolean created) {
    }
}
