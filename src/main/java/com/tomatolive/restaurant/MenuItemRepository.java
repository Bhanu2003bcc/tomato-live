package com.tomatolive.restaurant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {

    List<MenuItem> findByRestaurantIdAndRemovedAtIsNullOrderByName(UUID restaurantId);

    Optional<MenuItem> findByIdAndRestaurantIdAndRemovedAtIsNull(UUID id, UUID restaurantId);
}
