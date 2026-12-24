package com.tomatolive.order;

import java.util.UUID;

/** What the order module needs to know about dispatch. The dispatch module will implement it. */
public interface AssignmentLookup {

    boolean isAssignedTo(UUID orderId, UUID riderId);
}
