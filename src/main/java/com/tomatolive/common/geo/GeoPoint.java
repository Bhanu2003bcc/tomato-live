package com.tomatolive.common.geo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/** Latitude stops at 85 because Redis GEO cannot index positions closer to the poles. */
public record GeoPoint(
        @Schema(example = "28.6139") @NotNull @DecimalMin("-85") @DecimalMax("85") Double lat,
        @Schema(example = "77.2090") @NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {
}
