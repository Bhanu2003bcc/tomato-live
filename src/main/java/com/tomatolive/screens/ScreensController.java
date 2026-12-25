package com.tomatolive.screens;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.screens.ScreensDtos.OfferView;
import com.tomatolive.screens.ScreensDtos.OrderView;
import com.tomatolive.screens.ScreensDtos.OrdersResponse;
import com.tomatolive.screens.ScreensDtos.Place;
import com.tomatolive.screens.ScreensDtos.RestaurantsResponse;
import com.tomatolive.screens.ScreensStore.FoundOrder;
import com.tomatolive.user.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lists and details for people using the web app. */
@RestController
@RequestMapping({"/api/v1", "/api"})
class ScreensController {

    private final ScreensStore store;

    ScreensController(ScreensStore store) {
        this.store = store;
    }

    @GetMapping("/restaurants")
    @Tag(name = "Restaurants")
    @Operation(summary = "Find restaurants by their name or a dish (any signed-in user)",
            description = "At most 50 that have a menu: the nearest first when `lat` and `lng` are sent, otherwise by name.")
    RestaurantsResponse restaurants(@RequestParam(defaultValue = "") @Size(max = 100) String q,
            @RequestParam(required = false) @DecimalMin("-85") @DecimalMax("85") Double lat,
            @RequestParam(required = false) @DecimalMin("-180") @DecimalMax("180") Double lng) {
        return new RestaurantsResponse(
                store.restaurants(q.strip(), lat == null || lng == null ? null : new GeoPoint(lat, lng)));
    }

    @GetMapping("/restaurants/{id}")
    @Tag(name = "Restaurants")
    @Operation(summary = "A restaurant's name and place (any signed-in user)")
    Place restaurant(@PathVariable UUID id) {
        return store.restaurant(id)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Restaurant not found"));
    }

    @GetMapping("/orders")
    @Tag(name = "Orders")
    @Operation(summary = "List orders, newest first (customer, restaurant and rider: their own; admin: all)")
    OrdersResponse orders(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Set<OrderStatus> status,
            @RequestParam(required = false) Boolean paid, @RequestParam(required = false) UUID after,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        Set<OrderStatus> statuses = status == null || status.isEmpty() ? EnumSet.allOf(OrderStatus.class) : status;
        // One more than asked for shows whether there is another page.
        List<OrderView> found = store.orders(CurrentUser.from(jwt), statuses, paid, after, limit + 1);
        return found.size() <= limit ? new OrdersResponse(found, null)
                : new OrdersResponse(found.subList(0, limit), found.get(limit - 1).id());
    }

    @GetMapping("/orders/{id}/details")
    @Tag(name = "Orders")
    @Operation(summary = "An order with names, payment and history (its customer, restaurant or rider, or an admin)")
    OrderView order(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        FoundOrder found = store.order(CurrentUser.from(jwt), id)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found"));
        if (!found.visible()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "You do not have access to this resource");
        }
        return found.order();
    }

    @GetMapping("/riders/{id}/offers/{offerId}")
    @Tag(name = "Riders")
    @Operation(summary = "Where an open offer leads, and how long it lasts (that rider only)")
    OfferView offer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID offerId) {
        CurrentUser.from(jwt).requireSelf(Role.RIDER, id);
        OfferView offer = store.offer(id, offerId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Offer not found"));
        if (offer.secondsLeft() == 0) {
            throw new ApiException(ErrorCode.OFFER_UNAVAILABLE, "The offer has expired or was already answered");
        }
        return offer;
    }
}
