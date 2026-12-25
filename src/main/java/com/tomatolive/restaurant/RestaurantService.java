package com.tomatolive.restaurant;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.user.Role;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestaurantService {

    private final RestaurantRepository restaurants;
    private final MenuItemRepository menuItems;
    private final Clock clock;

    RestaurantService(RestaurantRepository restaurants, MenuItemRepository menuItems, Clock clock) {
        this.restaurants = restaurants;
        this.menuItems = menuItems;
        this.clock = clock;
    }

    @Transactional
    public void create(UUID userId, GeoPoint location) {
        restaurants.save(new Restaurant(userId, location));
    }

    /** Evaluation restaurants get a small fixed menu so orders can be placed at once. */
    @Transactional
    public void createWithSampleMenu(UUID userId, GeoPoint location) {
        create(userId, location);
        menuItems.saveAll(List.of(
                new MenuItem(userId, "Tomato Soup", new BigDecimal("100.00")),
                new MenuItem(userId, "Paneer Wrap", new BigDecimal("150.00")),
                new MenuItem(userId, "Veg Biryani", new BigDecimal("220.00"))));
    }

    @Transactional
    public MenuItem addMenuItem(CurrentUser caller, UUID restaurantId, String name, BigDecimal price) {
        caller.requireSelf(Role.RESTAURANT, restaurantId);
        return menuItems.save(
                new MenuItem(restaurantId, name, price.setScale(2, RoundingMode.UNNECESSARY)));
    }

    @Transactional
    public void removeMenuItem(CurrentUser caller, UUID restaurantId, UUID itemId) {
        caller.requireSelf(Role.RESTAURANT, restaurantId);
        menuItems.findByIdAndRestaurantIdAndRemovedAtIsNull(itemId, restaurantId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Menu item not found"))
                .remove(clock.instant());
    }

    @Transactional(readOnly = true)
    public GeoPoint location(UUID restaurantId) {
        return restaurants.findById(restaurantId).map(Restaurant::getLocation)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Restaurant not found"));
    }

    @Transactional(readOnly = true)
    public List<MenuItem> menu(UUID restaurantId) {
        if (!restaurants.existsById(restaurantId)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "Restaurant not found");
        }
        return menuItems.findByRestaurantIdAndRemovedAtIsNullOrderByName(restaurantId);
    }
}
