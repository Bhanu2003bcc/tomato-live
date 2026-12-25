package com.tomatolive.screens;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.rider.RiderLocations.LastLocation;
import com.tomatolive.rider.RiderLocations;
import com.tomatolive.screens.ScreensDtos.OverviewResponse;
import com.tomatolive.screens.ScreensDtos.RiderEntry;
import com.tomatolive.screens.ScreensDtos.RidersResponse;
import com.tomatolive.screens.ScreensStore.Waiting;
import com.tomatolive.user.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/v1/admin", "/api/admin"})
@Tag(name = "Admin")
class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);
    private static final int HOURS = 24;
    private static final int MAX_RIDERS = 200;

    private final ScreensStore store;
    private final RiderLocations locations;
    private final Clock clock;

    AdminController(ScreensStore store, RiderLocations locations, Clock clock) {
        this.store = store;
        this.locations = locations;
        this.clock = clock;
    }

    @GetMapping("/overview")
    @Operation(summary = "The last 24 hours in numbers (admin)")
    OverviewResponse overview(@AuthenticationPrincipal Jwt jwt) {
        requireAdmin(jwt);
        Waiting waiting = store.waitingForRider();
        return new OverviewResponse(clock.instant().minus(Duration.ofHours(HOURS)), store.ordersByStatus(HOURS),
                store.deliveredTotal(HOURS), waiting.count(), waiting.longestSeconds(), ridersOnline());
    }

    @GetMapping("/riders")
    @Operation(summary = "Riders seen in the last 10 minutes, at most 200 (admin)")
    RidersResponse riders(@AuthenticationPrincipal Jwt jwt) {
        requireAdmin(jwt);
        Map<UUID, LastLocation> seen = locations.recentlySeen(MAX_RIDERS);
        return new RidersResponse(store.riders(seen.keySet()).stream().map(rider -> {
            LastLocation last = seen.get(rider.id());
            return new RiderEntry(rider.id(), rider.name(), last.online(), last.seenAt(), last.point(),
                    rider.active(), rider.reserved(), rider.capacity());
        }).toList());
    }

    /** The other numbers come from PostgreSQL and stay useful without Redis. */
    private Long ridersOnline() {
        try {
            return locations.countOnline();
        } catch (DataAccessException e) {
            log.warn("Could not count online riders: {}", e.toString());
            return null;
        }
    }

    private static void requireAdmin(Jwt jwt) {
        if (CurrentUser.from(jwt).role() != Role.ADMIN) {
            throw new ApiException(ErrorCode.FORBIDDEN, "You do not have access to this resource");
        }
    }
}
