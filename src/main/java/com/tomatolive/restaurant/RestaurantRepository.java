package com.tomatolive.restaurant;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface RestaurantRepository extends JpaRepository<Restaurant, UUID> {
}
