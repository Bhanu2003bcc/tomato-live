package com.tomatolive.eval;

import com.tomatolive.common.geo.GeoPoint;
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
            @NotNull @Min(0) @Max(1000) Integer riders,
            @NotNull @Min(0) @Max(1000) Integer restaurants,
            @NotNull @Min(0) @Max(1000) Integer customers,
            @NotNull @Valid GeoPoint near,
            @NotNull @Min(1) @Max(100) Integer riderCapacity) {
    }

    record ActorsResponse(List<RiderActor> riders, List<Actor> restaurants, List<Actor> customers) {
    }

    record RiderActor(UUID id, String token, int capacity) {
    }

    record Actor(UUID id, String token) {
    }
}
