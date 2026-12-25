package com.tomatolive.restaurant;

import com.tomatolive.common.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "menu_items")
public class MenuItem extends BaseEntity {

    private UUID restaurantId;
    private String name;
    private BigDecimal price;
    private Instant removedAt;

    protected MenuItem() {
    }

    MenuItem(UUID restaurantId, String name, BigDecimal price) {
        super(UUID.randomUUID());
        this.restaurantId = restaurantId;
        this.name = name;
        this.price = price;
    }

    /** Takes the dish off the menu. The row stays, because past orders point at it. */
    void remove(Instant now) {
        removedAt = now;
    }

    public UUID getRestaurantId() {
        return restaurantId;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }
}
