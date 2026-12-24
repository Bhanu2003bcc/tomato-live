package com.tomatolive.support;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.support.DelayReport.DelayCategory;
import com.tomatolive.support.SupportDtos.AnsweredBy;
import com.tomatolive.support.SupportDtos.AskRequest;
import com.tomatolive.support.SupportDtos.AskResponse;
import com.tomatolive.support.SupportDtos.DelaysResponse;
import com.tomatolive.support.SupportDtos.LateOrder;
import com.tomatolive.user.Role;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
class SupportService {

    private static final int MAX_LISTED = 100;

    private final SupportFactsReader reader;
    private final OrderTimingsStore store;
    private final DelayClassifier classifier;
    private final AiAssistant assistant;
    private final JsonMapper json;
    private final Clock clock;

    SupportService(SupportFactsReader reader, OrderTimingsStore store, DelayClassifier classifier,
            AiAssistant assistant, JsonMapper json, Clock clock) {
        this.reader = reader;
        this.store = store;
        this.classifier = classifier;
        this.assistant = assistant;
        this.json = json;
        this.clock = clock;
    }

    AskResponse ask(CurrentUser caller, AskRequest request) {
        // First, so a stranger is refused before anything reaches the AI provider.
        SupportFacts before = reader.read(caller, request.orderId());
        SupportTools tools = new SupportTools(reader, json, caller, request.orderId());
        Optional<String> aiAnswer = assistant.answer(request.question(), tools);
        if (aiAnswer.isEmpty()) {
            // The AI may have used up several seconds before failing.
            SupportFacts now = tools.seen().isEmpty() ? before : reader.read(caller, request.orderId());
            return template(request, now);
        }
        SupportFacts now = reader.read(caller, request.orderId());
        if (tools.seen().stream().anyMatch(facts -> facts.status() != now.status())) {
            return template(request, now);
        }
        return new AskResponse(aiAnswer.get(), request.orderId(), now.status(), AnsweredBy.AI);
    }

    private static AskResponse template(AskRequest request, SupportFacts facts) {
        return new AskResponse(TemplateAnswers.answer(request.question(), facts), request.orderId(), facts.status(),
                AnsweredBy.TEMPLATE);
    }

    DelaysResponse delays(CurrentUser caller, int hours) {
        if (caller.role() != Role.ADMIN) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only admins can see the delay report");
        }
        Instant since = clock.instant().minus(Duration.ofHours(hours));
        Map<DelayCategory, Long> counts = new EnumMap<>(DelayCategory.class);
        record Entry(OrderTimings order, DelayReport delay) {
        }
        // Shortest delay at the head, so the queue keeps only the longest ones.
        PriorityQueue<Entry> worst = new PriorityQueue<>(Comparator.comparing((Entry e) -> e.delay().overrun()));
        store.forEachPlacedSince(since, order -> {
            DelayReport delay = classifier.classify(order);
            if (delay.late()) {
                counts.merge(delay.category(), 1L, Long::sum);
                worst.add(new Entry(order, delay));
                if (worst.size() > MAX_LISTED) {
                    worst.remove();
                }
            }
        });
        List<LateOrder> orders = worst.stream().sorted(worst.comparator().reversed())
                .map(e -> new LateOrder(e.order().orderId(), e.order().status(), e.delay().category(),
                        e.delay().step(), e.delay().taken().toMinutes(), e.delay().allowed().toMinutes())).toList();
        return new DelaysResponse(since, counts.values().stream().mapToLong(Long::longValue).sum(), counts, orders);
    }
}
