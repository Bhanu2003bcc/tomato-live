package com.tomatolive.rider;

import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.user.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Riders")
class RiderLocationController {

    private final RiderLocations locations;

    RiderLocationController(RiderLocations locations) {
        this.locations = locations;
    }

    record LocationResponse(@Schema(example = "28.6139") double lat, @Schema(example = "77.2090") double lng,
            Instant recordedAt) {
    }

    @PostMapping({"/api/v1/riders/{id}/location", "/api/riders/{id}/location"})
    @Operation(summary = "Report the rider's position (that rider only)",
            description = "Send every 5 seconds. A rider silent for 60 seconds is offline and gets no offers.")
    LocationResponse report(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @Valid @RequestBody GeoPoint location) {
        CurrentUser.from(jwt).requireSelf(Role.RIDER, id);
        Instant recordedAt = locations.record(Map.of(id, location));
        return new LocationResponse(location.lat(), location.lng(), recordedAt);
    }
}
