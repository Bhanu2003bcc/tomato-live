package com.tomatolive.common.geo;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/** Latitude stops at 85 because Redis GEO cannot index positions closer to the poles. */
public record GeoPoint(
        @NotNull @DecimalMin("-85") @DecimalMax("85") Double lat,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {
}
