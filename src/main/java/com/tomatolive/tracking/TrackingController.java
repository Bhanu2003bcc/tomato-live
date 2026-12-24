package com.tomatolive.tracking;

import com.tomatolive.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Tag(name = "Orders")
class TrackingController {

    private final TrackingService tracking;
    private final TrackingHub hub;
    private final Clock clock;

    TrackingController(TrackingService tracking, TrackingHub hub, Clock clock) {
        this.tracking = tracking;
        this.hub = hub;
        this.clock = clock;
    }

    @GetMapping(path = "/api/orders/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Follow an order live (its customer, or an admin)", description = """
            Server-Sent Events. Send the token in the Authorization header.

            - `snapshot`, always first: order_id, status, location, eta
            - `status`: status, changed_at
            - `location`: lat, lng, recorded_at, stale
            - `eta`: eta_seconds (an estimate) or unavailable_reason

            The stream ends when the order is delivered or cancelled, or the token expires. After any other
            disconnection, connect again: a new snapshot makes up for whatever was missed.""")
    ResponseEntity<SseEmitter> track(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        tracking.requireAccess(CurrentUser.from(jwt), id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                // Asks nginx and similar proxies not to hold events back.
                .header("X-Accel-Buffering", "no")
                .body(hub.open(id, Duration.between(clock.instant(), jwt.getExpiresAt())));
    }
}
