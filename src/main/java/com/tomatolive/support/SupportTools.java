package com.tomatolive.support;

import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.order.OrderStatus;
import com.tomatolive.support.DelayReport.DelayCategory;
import com.tomatolive.support.DelayReport.Step;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import tools.jackson.databind.json.JsonMapper;

/**
 * The AI's only access to data, made for one request. The caller and the order are fixed here and the tools
 * take no arguments, so nothing the model writes can point them at another order. Each call still checks
 * ownership and reads fresh data. Results hold no names, IDs or coordinates, because they leave our system.
 */
final class SupportTools {

    static final String DELAY_TOOL = "getDelayInformation";
    private static final String NO_ARGUMENTS = "{\"type\":\"object\",\"properties\":{}}";

    private final SupportFactsReader reader;
    private final JsonMapper json;
    private final CurrentUser caller;
    private final UUID orderId;
    private final Map<String, String> results = new LinkedHashMap<>();
    private final List<SupportFacts> seen = new ArrayList<>();

    SupportTools(SupportFactsReader reader, JsonMapper json, CurrentUser caller, UUID orderId) {
        this.reader = reader;
        this.json = json;
        this.caller = caller;
        this.orderId = orderId;
    }

    record Details(OrderStatus status, int itemCount, BigDecimal total, boolean paid) {
    }

    record Tracking(OrderStatus status, boolean riderAssigned, Long estimatedArrivalMinutes,
            String arrivalUnavailableReason) {
    }

    record TimelineEntry(String event, long minutesAgo) {
    }

    record Delay(boolean late, DelayCategory category, Step slowStep, Long minutesTaken, Long minutesExpected,
            String underlyingReason) {
    }

    List<ToolCallback> callbacks() {
        return List.of(
                tool("getOrderDetails", "Status, number of items, total price and whether the order is paid.",
                        SupportTools::details),
                tool("getOrderTracking", "Current status, whether a rider is assigned, and the estimated arrival.",
                        SupportTools::tracking),
                tool("getOrderTimeline", "What has happened to the order so far and how many minutes ago.",
                        SupportTools::timeline),
                tool(DELAY_TOOL, "Whether the order is late and which step was slow. Use it for any question "
                        + "about lateness, waiting or reasons.", SupportTools::delay));
    }

    /** What the model has been told, by tool name. */
    Map<String, String> results() {
        return results;
    }

    List<SupportFacts> seen() {
        return seen;
    }

    private ToolCallback tool(String name, String description, Function<SupportFacts, Object> view) {
        return FunctionToolCallback.builder(name, (Map<String, Object> ignored) -> {
            SupportFacts facts = reader.read(caller, orderId);
            seen.add(facts);
            String result = json.writeValueAsString(view.apply(facts));
            results.merge(name, result, (first, second) -> first + "\n" + second);
            return result;
        }).description(description).inputType(Map.class).inputSchema(NO_ARGUMENTS)
                .toolCallResultConverter((result, type) -> (String) result).build();
    }

    static Details details(SupportFacts facts) {
        OrderTimings order = facts.timings();
        return new Details(facts.status(), order.itemCount(), order.total(), order.paidAt() != null);
    }

    static Tracking tracking(SupportFacts facts) {
        Long eta = facts.etaMinutes();
        return new Tracking(facts.status(), facts.riderAssigned(), eta, eta != null ? null
                : String.valueOf(facts.tracking().eta().unavailableReason()));
    }

    static List<TimelineEntry> timeline(SupportFacts facts) {
        OrderTimings order = facts.timings();
        Map<String, Instant> events = new LinkedHashMap<>();
        events.put("PLACED", order.placedAt());
        events.put("PAID", order.paidAt());
        events.put("ACCEPTED_BY_RESTAURANT", order.acceptedAt());
        events.put("READY", order.readyAt());
        events.put("RIDER_ASSIGNED", order.assignedAt());
        events.put("PICKED_UP", order.pickedUpAt());
        events.put("DELIVERED", order.deliveredAt());
        events.put("CANCELLED", order.cancelledAt());
        return events.entrySet().stream().filter(event -> event.getValue() != null)
                .map(event -> new TimelineEntry(event.getKey(),
                        Duration.between(event.getValue(), order.readAt()).toMinutes())).toList();
    }

    static Delay delay(SupportFacts facts) {
        DelayReport delay = facts.delay();
        if (!delay.late()) {
            return new Delay(false, null, null, null, null, null);
        }
        return new Delay(true, delay.category(), delay.step(), delay.taken().toMinutes(),
                delay.allowed().toMinutes(), "NOT_RECORDED");
    }
}
