package com.tomatolive.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.user.Role;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class OrderStateMachineTest {

    /** Written out separately from the production table, from section 6 of the requirements. */
    private static final Map<String, Set<Role>> EXPECTED = Map.of(
            "PLACED>ACCEPTED", Set.of(Role.RESTAURANT),
            "ACCEPTED>READY", Set.of(Role.RESTAURANT),
            "READY>PICKED_UP", Set.of(Role.RIDER),
            "PICKED_UP>DELIVERED", Set.of(Role.RIDER),
            "PLACED>CANCELLED", Set.of(Role.CUSTOMER, Role.RESTAURANT, Role.ADMIN),
            "ACCEPTED>CANCELLED", Set.of(Role.RESTAURANT, Role.ADMIN),
            "READY>CANCELLED", Set.of(Role.ADMIN));

    /** All 6 x 6 status pairs for all 4 roles. */
    static Stream<Arguments> everyCombination() {
        return Stream.of(OrderStatus.values()).flatMap(from -> Stream.of(OrderStatus.values())
                .flatMap(to -> Stream.of(Role.values()).map(role -> Arguments.of(from, to, role))));
    }

    @ParameterizedTest
    @MethodSource("everyCombination")
    void allowsExactlyTheDocumentedTransitions(OrderStatus from, OrderStatus to, Role role) {
        Set<Role> roles = EXPECTED.get(from + ">" + to);
        ErrorCode expected = roles == null ? ErrorCode.ILLEGAL_TRANSITION
                : roles.contains(role) ? null : ErrorCode.FORBIDDEN;

        ErrorCode actual = null;
        try {
            OrderStateMachine.check(from, to, role);
        } catch (ApiException e) {
            actual = e.code();
        }
        assertThat(actual).isEqualTo(expected);
    }
}
