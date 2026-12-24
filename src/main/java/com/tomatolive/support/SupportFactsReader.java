package com.tomatolive.support;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.tracking.TrackingService;
import com.tomatolive.tracking.TrackingView;
import com.tomatolive.user.Role;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The only way support code gets order data. Every read checks that the caller owns the order. */
@Component
class SupportFactsReader {

    private final OrderTimingsStore store;
    private final TrackingService tracking;
    private final DelayClassifier classifier;

    SupportFactsReader(OrderTimingsStore store, TrackingService tracking, DelayClassifier classifier) {
        this.store = store;
        this.tracking = tracking;
        this.classifier = classifier;
    }

    SupportFacts read(CurrentUser caller, UUID orderId) {
        SupportFacts facts = readOnce(caller, orderId);
        // Tracking is a second read. If the order moved on in between, take both again.
        return facts.status() == facts.tracking().status() ? facts : readOnce(caller, orderId);
    }

    private SupportFacts readOnce(CurrentUser caller, UUID orderId) {
        OrderTimings timings = store.find(orderId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Order not found"));
        caller.requireSelf(Role.CUSTOMER, timings.customerId());
        TrackingView view = tracking.current(caller, orderId);
        return new SupportFacts(timings, view, classifier.classify(timings));
    }
}
