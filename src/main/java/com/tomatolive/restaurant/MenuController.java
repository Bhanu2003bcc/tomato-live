package com.tomatolive.restaurant;

import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.restaurant.MenuDtos.AddItemRequest;
import com.tomatolive.restaurant.MenuDtos.ItemResponse;
import com.tomatolive.restaurant.MenuDtos.MenuResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/v1/restaurants/{id}/menu", "/api/restaurants/{id}/menu"})
@Tag(name = "Restaurants")
class MenuController {

    private final RestaurantService restaurants;

    MenuController(RestaurantService restaurants) {
        this.restaurants = restaurants;
    }

    @GetMapping
    @Operation(summary = "A restaurant's menu, with the item IDs an order needs (any signed-in user)")
    MenuResponse menu(@PathVariable UUID id) {
        return new MenuResponse(restaurants.menu(id).stream().map(ItemResponse::of).toList());
    }

    @PostMapping
    @Operation(summary = "Add a menu item (that restaurant)")
    @ResponseStatus(HttpStatus.CREATED)
    ItemResponse add(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody AddItemRequest request) {
        return ItemResponse.of(
                restaurants.addMenuItem(CurrentUser.from(jwt), id, request.name(), request.price()));
    }

    @DeleteMapping("/{itemId}")
    @Operation(summary = "Take a dish off the menu (that restaurant)", description = "Past orders keep it.")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID itemId) {
        restaurants.removeMenuItem(CurrentUser.from(jwt), id, itemId);
    }
}
