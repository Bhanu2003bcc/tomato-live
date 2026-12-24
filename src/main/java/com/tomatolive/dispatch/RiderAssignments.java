package com.tomatolive.dispatch;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Read-only assignment facts for other modules. */
@Component
public class RiderAssignments {

    private final DispatchStore store;

    RiderAssignments(DispatchStore store) {
        this.store = store;
    }

    /** The rider delivering the order now. Empty before acceptance and after delivery or cancellation. */
    public Optional<UUID> activeRider(UUID orderId) {
        return store.activeRider(orderId);
    }
}
