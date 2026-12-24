package com.tomatolive.eval;

import com.tomatolive.common.geo.GeoPoint;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

final class EvalDtos {

    private EvalDtos() {
    }

    record ActorsRequest(
            @Schema(example = "10") @NotNull @Min(0) @Max(1000) Integer riders,
            @Schema(example = "5") @NotNull @Min(0) @Max(1000) Integer restaurants,
            @Schema(example = "20") @NotNull @Min(0) @Max(1000) Integer customers,
            @NotNull @Valid GeoPoint near,
            @Schema(example = "2") @NotNull @Min(1) @Max(100) Integer riderCapacity) {
    }

    record ActorsResponse(List<RiderActor> riders, List<Actor> restaurants, List<Actor> customers) {
    }

    record RiderActor(UUID id, @Schema(example = "eyJhbGciOiJIUzI1NiJ9...") String token,
            @Schema(example = "2") int capacity) {
    }

    record Actor(UUID id, @Schema(example = "eyJhbGciOiJIUzI1NiJ9...") String token) {
    }
}
