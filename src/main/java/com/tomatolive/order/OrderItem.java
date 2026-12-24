package com.tomatolive.order;

import com.tomatolive.common.persistence.BaseEntity;
import com.tomatolive.restaurant.MenuItem;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "order_items")
class OrderItem extends BaseEntity {

    private UUID orderId;
    private UUID menuItemId;
    private String name;
    private BigDecimal unitPrice;
    private int quantity;

    protected OrderItem() {
    }

    OrderItem(UUID orderId, MenuItem menuItem, int quantity) {
        super(UUID.randomUUID());
        this.orderId = orderId;
        this.menuItemId = menuItem.getId();
        this.name = menuItem.getName();
        this.unitPrice = menuItem.getPrice();
        this.quantity = quantity;
    }

    UUID getMenuItemId() {
        return menuItemId;
    }

    String getName() {
        return name;
    }

    BigDecimal getUnitPrice() {
        return unitPrice;
    }

    int getQuantity() {
        return quantity;
    }
}
