package com.tomatolive.support;

import com.tomatolive.support.DelayReport.Step;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Plain answers built only from facts. Used without AI, and whenever the AI fails or cannot be trusted. */
final class TemplateAnswers {

    static final String NO_RIDER = "No rider assignment is recorded yet.";
    private static final Pattern ASKS_ABOUT_DELAY = Pattern.compile(
            "\\b(late|delay\\w*|why|slow\\w*|long|stuck|wait\\w*|taking|reason)\\b", Pattern.CASE_INSENSITIVE);

    private TemplateAnswers() {
    }

    static String answer(String question, SupportFacts facts) {
        List<String> parts = new ArrayList<>();
        parts.add(status(facts));
        if (!facts.status().isFinal()) {
            parts.add(riderAndArrival(facts));
        }
        if (facts.delay().late()) {
            parts.add(delay(facts));
        } else if (ASKS_ABOUT_DELAY.matcher(question).find()) {
            parts.add("No delay is recorded for this order.");
        }
        return String.join(" ", parts);
    }

    private static String status(SupportFacts facts) {
        OrderTimings order = facts.timings();
        return switch (facts.status()) {
            case PLACED -> order.paidAt() == null ? "Your order is placed and waiting for payment."
                    : "Your order is paid and waiting for the restaurant to accept it.";
            case ACCEPTED -> "The restaurant has accepted your order and has not marked it ready yet.";
            case READY -> "Your order is ready at the restaurant and has not been picked up yet.";
            case PICKED_UP -> "Your order has been picked up and has not been delivered yet.";
            case DELIVERED -> "Your order was delivered " + ago(order, order.deliveredAt()) + ".";
            case CANCELLED -> "Your order was cancelled " + ago(order, order.cancelledAt()) + ".";
        };
    }

    private static String riderAndArrival(SupportFacts facts) {
        if (!facts.riderAssigned()) {
            return NO_RIDER + " An arrival time is not available.";
        }
        Long eta = facts.etaMinutes();
        if (eta != null) {
            return "A rider is assigned. The estimated arrival is in about " + minutes(eta)
                    + ", based on the rider's last known location.";
        }
        return "A rider is assigned. An arrival time is not available because the rider's current location is unknown.";
    }

    private static String delay(SupportFacts facts) {
        DelayReport delay = facts.delay();
        boolean finished = facts.status().isFinal();
        String opening = finished ? "It was late. " : "It is running late. ";
        if (delay.step() == null) {
            return opening + (finished ? "It took " + minutes(delay.taken()) + " from payment to delivery"
                    : "It has been " + minutes(delay.taken()) + " since payment")
                    + ", but no single step explains the delay, so the reason is unknown.";
        }
        return opening + "The slow step was " + describe(delay.step()) + ": " + minutes(delay.taken())
                + ", where up to " + minutes(delay.allowed()) + " is expected. "
                + "The underlying reason is not recorded.";
    }

    private static String describe(Step step) {
        return switch (step) {
            case RESTAURANT_ACCEPTANCE -> "waiting for the restaurant to accept the order";
            case PREPARATION -> "preparation at the restaurant";
            case RIDER_SEARCH -> "finding a rider";
            case PICKUP -> "waiting for the rider to collect the order";
            case DELIVERY -> "the trip from the restaurant to you";
        };
    }

    private static String ago(OrderTimings order, Instant time) {
        long minutes = Duration.between(time, order.readAt()).toMinutes();
        return minutes < 1 ? "less than a minute ago" : minutes(minutes) + " ago";
    }

    private static String minutes(Duration duration) {
        return minutes(duration.toMinutes());
    }

    private static String minutes(long minutes) {
        return minutes == 1 ? "1 minute" : minutes + " minutes";
    }
}
