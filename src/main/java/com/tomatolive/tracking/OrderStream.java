package com.tomatolive.tracking;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import com.tomatolive.order.OrderAccess.StatusChange;
import com.tomatolive.tracking.TrackingService.Route;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Everyone on this server who is watching one order.
 *
 * <p>Any trigger just calls {@link #signal}. One task at a time then compares what is true now with what each
 * viewer was last told, and sends the difference. Triggers may therefore be lost, repeated or bunched
 * together without viewers seeing anything wrong, and a slow viewer never blocks whoever sent the trigger.
 */
class OrderStream {

    private static final Logger log = LoggerFactory.getLogger(OrderStream.class);

    /** Loads and publishes state; implemented by the hub. */
    interface Source {

        Route loadRoute(UUID orderId);

        TrackingView view(Route route);

        void riderChanged(OrderStream stream, UUID previous, UUID current);
    }

    private static final class Viewer {
        private final SseEmitter emitter;
        /** Null until the snapshot has been sent. */
        private TrackingView lastSent;
        private int statusesSent;

        private Viewer(SseEmitter emitter) {
            this.emitter = emitter;
        }
    }

    private final UUID orderId;
    private final Source source;
    private final Executor executor;
    private final List<Viewer> viewers = new CopyOnWriteArrayList<>();
    private final AtomicInteger signals = new AtomicInteger();
    private volatile boolean reload = true;
    private volatile boolean heartbeat;
    /** Written only by the single running task. */
    private volatile Route route;

    OrderStream(UUID orderId, Source source, Executor executor) {
        this.orderId = orderId;
        this.source = source;
        this.executor = executor;
    }

    void add(SseEmitter emitter, int limit) {
        if (viewers.size() >= limit) {
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Too many open streams for this order");
        }
        viewers.add(new Viewer(emitter));
    }

    void remove(SseEmitter emitter) {
        viewers.removeIf(viewer -> viewer.emitter == emitter);
    }

    boolean isEmpty() {
        return viewers.isEmpty();
    }

    UUID orderId() {
        return orderId;
    }

    UUID riderId() {
        Route known = route;
        return known == null ? null : known.riderId();
    }

    void riderMoved() {
        signal();
    }

    void orderChanged() {
        reload = true;
        signal();
    }

    /** Re-reads everything, which repairs any missed trigger, and keeps idle connections open. */
    void tick() {
        heartbeat = true;
        orderChanged();
    }

    void close() {
        viewers.forEach(viewer -> viewer.emitter.complete());
    }

    /** Starts the task unless it is already running, in which case it goes round once more. */
    private void signal() {
        if (signals.getAndIncrement() == 0) {
            executor.execute(this::drain);
        }
    }

    private void drain() {
        int handled = signals.get();
        do {
            try {
                update();
            } catch (RuntimeException e) {
                // The next tick tries again.
                reload = true;
                log.warn("Could not update trackers of order {}: {}", orderId, e.toString());
            }
            handled = signals.addAndGet(-handled);
        } while (handled != 0);
    }

    private void update() {
        if (reload) {
            reload = false;
            UUID previous = riderId();
            route = source.loadRoute(orderId);
            if (!Objects.equals(previous, route.riderId())) {
                source.riderChanged(this, previous, route.riderId());
            }
        }
        boolean keepAlive = heartbeat;
        heartbeat = false;
        TrackingView view = source.view(route);
        for (Viewer viewer : viewers) {
            try {
                tell(viewer, view, keepAlive);
                if (view.status().isFinal()) {
                    viewer.emitter.complete();
                }
            } catch (IOException | IllegalStateException e) {
                // The viewer has gone. The emitter's own callbacks also remove it.
                remove(viewer.emitter);
            }
        }
    }

    private void tell(Viewer viewer, TrackingView view, boolean keepAlive) throws IOException {
        List<StatusChange> history = route.order().history();
        TrackingView last = viewer.lastSent;
        if (last == null) {
            send(viewer, "snapshot", view);
        } else {
            // From history, so quick successive changes are each reported, in order.
            for (StatusChange change : history.subList(Math.min(viewer.statusesSent, history.size()), history.size())) {
                send(viewer, "status", change);
            }
            if (view.location() != null && !view.location().equals(last.location())) {
                send(viewer, "location", view.location());
            }
            if (!view.eta().equals(last.eta())) {
                send(viewer, "eta", view.eta());
            }
            if (keepAlive) {
                viewer.emitter.send(SseEmitter.event().comment("keep-alive"));
            }
        }
        viewer.lastSent = view;
        viewer.statusesSent = history.size();
    }

    private static void send(Viewer viewer, String name, Object data) throws IOException {
        viewer.emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
    }
}
