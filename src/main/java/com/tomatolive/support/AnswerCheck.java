package com.tomatolive.support;

import com.tomatolive.order.OrderStatus;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Compares an AI answer with what the tools returned. It is strict on purpose: a wrongly refused answer only
 * costs the customer nicer wording, while a wrongly accepted one would tell them something untrue.
 */
final class AnswerCheck {

    private static final int MAX_LENGTH = 800;
    private static final Pattern NUMBER = Pattern.compile("\\p{Nd}+");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+");
    private static final Pattern NUMBER_WORD = words("(two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
            + "|\\w+teen|twenty|thirty|forty|fifty|sixty|half|quarter|couple|few|several|an|one)[\\s-]+(\\w+[\\s-]+)?"
            + "(minutes?|mins?|hours?|seconds?)");
    private static final Pattern ARRIVAL = words("arriv\\w*|eta|reach\\w*|with you|to you|be there|away|deliver\\w* (in|by|at|within)");

    private static final Pattern DELAY = words("late|later|delay\\w*|slow\\w*|longer");
    private static final Pattern NEVER_KNOWN = words("traffic|weather|rain\\w*|storm|accident|crash\\w*|puncture|breakdown"
            + "|broke down|busy|understaffed|staff|refund\\w*|compensat\\w*|voucher|coupon|discount|named|called|name is"
            + "|phone|call you|https?|www");

    /** A claim that is only true in some situations. */
    private record Claim(Pattern words, Predicate<SupportFacts> holds) {
    }

    private static final List<Claim> CLAIMS = List.of(
            claim("(has|have|was|were|is|been|already|successfully) (now |already |been |successfully )*(delivered|completed)|(has|have) arrived",
                    OrderStatus.DELIVERED),
            claim("(has|was|is|been|already) (now |already |been )*cancell?ed", OrderStatus.CANCELLED),
            claim("(has|have|was|is|been|already) (now |already |been )*(picked|collected)( it| your order| the order)?( up)?"
                    + "|on (its|the|their|his|her) way|out for delivery|en route", OrderStatus.PICKED_UP, OrderStatus.DELIVERED),
            claim("(is|are|has been|been) (now |already |currently )*ready", OrderStatus.READY),
            new Claim(words("(rider|driver|courier) (is|has been|was) (now |already |currently )*(assigned|heading|coming|waiting)"),
                    facts -> facts.timings().assignedAt() != null),
            new Claim(words("(is|was|been|running|currently|slightly|a bit|bit) (running |currently |slightly |a bit )*(late|delayed)"),
                    facts -> facts.delay().late()),
            new Claim(words("not (running )?(late|delayed)|on time|no delay"), facts -> !facts.delay().late()));

    private AnswerCheck() {
    }

    /** The reason to refuse the answer, or empty if it agrees with the facts. */
    static Optional<String> problem(String answer, SupportTools tools) {
        if (answer == null || answer.isBlank()) {
            return Optional.of("empty");
        }
        if (tools.results().isEmpty()) {
            return Optional.of("no tool used");
        }
        if (answer.length() > MAX_LENGTH) {
            return Optional.of("too long");
        }
        // The rules below read English only.
        if (answer.codePoints().anyMatch(c -> c > 127 && Character.isLetter(c))) {
            return Optional.of("not English");
        }
        if (NEVER_KNOWN.matcher(answer).find()) {
            return Optional.of("claims something the system does not know");
        }
        if (NUMBER_WORD.matcher(answer).find() || !numbers(String.join(" ", tools.results().values()))
                .containsAll(numbers(answer))) {
            return Optional.of("number not found in the tool results");
        }
        if (DELAY.matcher(answer).find() && !tools.results().containsKey(SupportTools.DELAY_TOOL)) {
            return Optional.of("talks about a delay without looking it up");
        }
        Set<String> arrivals = tools.seen().stream().filter(facts -> facts.etaMinutes() != null)
                .map(facts -> facts.etaMinutes().toString()).collect(Collectors.toSet());
        for (String sentence : SENTENCE_END.split(answer)) {
            if (ARRIVAL.matcher(sentence).find() && !arrivals.containsAll(numbers(sentence))) {
                return Optional.of("arrival time does not match");
            }
        }
        SupportFacts latest = tools.seen().getLast();
        return CLAIMS.stream().filter(claim -> claim.words().matcher(answer).find() && !claim.holds().test(latest))
                .findFirst().map(claim -> "status or delay does not match");
    }

    private static Set<String> numbers(String text) {
        return NUMBER.matcher(text).results().map(MatchResult::group).collect(Collectors.toSet());
    }

    private static Claim claim(String words, OrderStatus... allowed) {
        return new Claim(words(words), facts -> List.of(allowed).contains(facts.status()));
    }

    /** Skips words that directly follow a "not", so "has not been delivered" is no claim of delivery. */
    private static Pattern words(String alternatives) {
        return Pattern.compile("(?<!not |not yet |n't )\\b(" + alternatives + ")\\b", Pattern.CASE_INSENSITIVE);
    }
}
