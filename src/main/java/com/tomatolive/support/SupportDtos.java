package com.tomatolive.support;

import com.tomatolive.order.OrderStatus;
import com.tomatolive.support.DelayReport.DelayCategory;
import com.tomatolive.support.DelayReport.Step;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SupportDtos {

    private SupportDtos() {
    }

    record AskRequest(@NotNull UUID orderId, @NotBlank @Size(max = 500) String question) {
    }

    enum AnsweredBy {
        AI, TEMPLATE
    }

    /** @param status read from the order itself, never taken from the answer text */
    record AskResponse(String answer, UUID orderId, OrderStatus status, AnsweredBy answeredBy) {
    }

    /** @param orders the longest delays first, at most 100; the counts cover every late order */
    record DelaysResponse(Instant since, long lateOrders, Map<DelayCategory, Long> byCategory, List<LateOrder> orders) {
    }

    /** @param slowStep null when no single step explains the delay */
    record LateOrder(UUID orderId, OrderStatus status, DelayCategory category, Step slowStep, long minutesTaken,
            long minutesExpected) {
    }
}
