package com.tomatolive.restaurant;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.persistence.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Shares its ID with the restaurant's user account. */
@Entity
@Table(name = "restaurants")
public class Restaurant extends BaseEntity {

    private double lat;
    private double lng;

    protected Restaurant() {
    }

    Restaurant(UUID userId, GeoPoint location) {
        super(userId);
        this.lat = location.lat();
        this.lng = location.lng();
    }

    public GeoPoint getLocation() {
        return new GeoPoint(lat, lng);
    }
}
