package com.tomatolive.support;

import com.tomatolive.order.OrderStatus;
import com.tomatolive.support.DelayReport.DelayCategory;
import com.tomatolive.support.DelayReport.Step;
import io.swagger.v3.oas.annotations.media.Schema;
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

    record AskRequest(@NotNull UUID orderId,
            @Schema(example = "Where is my order?") @NotBlank @Size(max = 500) String question) {
    }

    enum AnsweredBy {
        AI, TEMPLATE
    }

    /** @param status read from the order itself, never taken from the answer text */
    record AskResponse(
            @Schema(example = "Your order is ready at the restaurant and has not been picked up yet.") String answer,
            UUID orderId, @Schema(example = "READY") OrderStatus status, AnsweredBy answeredBy) {
    }

    /** @param orders the longest delays first, at most 100; the counts cover every late order */
    record DelaysResponse(Instant since, @Schema(example = "3") long lateOrders,
            @Schema(example = "{\"RIDER_UNAVAILABLE\": 2, \"PICKUP_DELAY\": 1}") Map<DelayCategory, Long> byCategory,
            List<LateOrder> orders) {
    }

    /** @param slowStep null when no single step explains the delay */
    record LateOrder(UUID orderId, @Schema(example = "READY") OrderStatus status,
            @Schema(example = "RIDER_UNAVAILABLE") DelayCategory category,
            @Schema(example = "RIDER_SEARCH") Step slowStep, @Schema(example = "12") long minutesTaken,
            @Schema(example = "5") long minutesExpected) {
    }
}
