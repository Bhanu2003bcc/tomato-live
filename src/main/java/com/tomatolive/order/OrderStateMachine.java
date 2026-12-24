package com.tomatolive.order;

import static com.tomatolive.order.OrderStatus.ACCEPTED;
import static com.tomatolive.order.OrderStatus.CANCELLED;
import static com.tomatolive.order.OrderStatus.DELIVERED;
import static com.tomatolive.order.OrderStatus.PICKED_UP;
import static com.tomatolive.order.OrderStatus.PLACED;
import static com.tomatolive.order.OrderStatus.READY;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.user.Role;
import java.util.Map;
import java.util.Set;

/** The complete list of legal status changes and who may make them. Anything absent is illegal. */
final class OrderStateMachine {

    private record Transition(OrderStatus from, OrderStatus to) {
    }

    private static final Map<Transition, Set<Role>> ALLOWED = Map.of(
            new Transition(PLACED, ACCEPTED), Set.of(Role.RESTAURANT),
            new Transition(ACCEPTED, READY), Set.of(Role.RESTAURANT),
            new Transition(READY, PICKED_UP), Set.of(Role.RIDER),
            new Transition(PICKED_UP, DELIVERED), Set.of(Role.RIDER),
            new Transition(PLACED, CANCELLED), Set.of(Role.CUSTOMER, Role.RESTAURANT, Role.ADMIN),
            new Transition(ACCEPTED, CANCELLED), Set.of(Role.RESTAURANT, Role.ADMIN),
            new Transition(READY, CANCELLED), Set.of(Role.ADMIN));

    private OrderStateMachine() {
    }

    static void check(OrderStatus from, OrderStatus to, Role role) {
        Set<Role> roles = ALLOWED.get(new Transition(from, to));
        if (roles == null) {
            throw new ApiException(ErrorCode.ILLEGAL_TRANSITION,
                    "Order cannot move from " + from + " to " + to);
        }
        if (!roles.contains(role)) {
            throw new ApiException(ErrorCode.FORBIDDEN,
                    "Your role cannot move an order from " + from + " to " + to);
        }
    }
}
