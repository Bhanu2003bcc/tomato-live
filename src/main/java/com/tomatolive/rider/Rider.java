package com.tomatolive.rider;

import com.tomatolive.common.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Shares its ID with the rider's user account. */
@Entity
@Table(name = "riders")
public class Rider extends BaseEntity {

    /** How many orders the rider may carry at once. */
    private int capacity;

    protected Rider() {
    }

    Rider(UUID userId, int capacity) {
        super(userId);
        this.capacity = capacity;
    }

    public int getCapacity() {
        return capacity;
    }
}
