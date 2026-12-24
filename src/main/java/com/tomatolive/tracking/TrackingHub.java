package com.tomatolive.tracking;

import com.tomatolive.tracking.TrackingService.Route;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** All tracking streams open on this server. Other servers have their own hub and receive the same triggers. */
@Component
class TrackingHub implements OrderStream.Source, SmartLifecycle {

    /** Leaves most database connections for ordinary requests when many streams refresh at once. */
    private static final int MAX_CONCURRENT_LOADS = 4;

    private final TrackingService tracking;
    private final TrackingProperties properties;
    private final ConcurrentHashMap<UUID, OrderStream> streams = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Set<OrderStream>> streamsByRider = new ConcurrentHashMap<>();
    /** Virtual threads, because writing to a slow connection blocks. */
    private final Executor executor = Thread::startVirtualThread;
    private final Semaphore loads = new Semaphore(MAX_CONCURRENT_LOADS);
    private volatile boolean running;

    TrackingHub(TrackingService tracking, TrackingProperties properties) {
        this.tracking = tracking;
        this.properties = properties;
    }

    /** The caller must already have been authorized. The stream closes after the given time at the latest. */
    SseEmitter open(UUID orderId, Duration lifetime) {
        SseEmitter emitter = new SseEmitter(lifetime.toMillis());
        emitter.onCompletion(() -> remove(orderId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> remove(orderId, emitter));
        // compute() is atomic per order, so a stream cannot be dropped as empty while a viewer joins it.
        OrderStream joined = streams.compute(orderId, (id, existing) -> {
            OrderStream stream = existing == null ? new OrderStream(id, this, executor) : existing;
            stream.add(emitter, properties.maxStreamsPerOrder());
            return stream;
        });
        joined.orderChanged();
        return emitter;
    }

    void orderChanged(UUID orderId) {
        OrderStream stream = streams.get(orderId);
        if (stream != null) {
            stream.orderChanged();
        }
    }

    void riderMoved(UUID riderId) {
        streamsByRider.getOrDefault(riderId, Set.of()).forEach(OrderStream::riderMoved);
    }

    @Scheduled(fixedDelayString = "PT15S")
    void tick() {
        streams.values().forEach(OrderStream::tick);
    }

    int openStreams() {
        return streams.size();
    }

    int trackedRiders() {
        return streamsByRider.size();
    }

    private void remove(UUID orderId, SseEmitter emitter) {
        OrderStream stream = streams.get(orderId);
        if (stream == null) {
            return;
        }
        stream.remove(emitter);
        streams.computeIfPresent(orderId, (id, current) -> current == stream && current.isEmpty() ? null : current);
        if (streams.get(orderId) != stream) {
            stopFollowing(stream, stream.riderId());
        }
    }

    private void stopFollowing(OrderStream stream, UUID riderId) {
        if (riderId != null) {
            streamsByRider.computeIfPresent(riderId, (id, set) -> {
                set.remove(stream);
                return set.isEmpty() ? null : set;
            });
        }
    }

    @Override
    public Route loadRoute(UUID orderId) {
        loads.acquireUninterruptibly();
        try {
            return tracking.route(orderId);
        } finally {
            loads.release();
        }
    }

    @Override
    public TrackingView view(Route route) {
        return tracking.view(route);
    }

    @Override
    public void riderChanged(OrderStream stream, UUID previous, UUID current) {
        stopFollowing(stream, previous);
        if (current != null) {
            streamsByRider.compute(current, (id, set) -> {
                Set<OrderStream> updated = set == null ? ConcurrentHashMap.newKeySet() : set;
                updated.add(stream);
                return updated;
            });
            // The last viewer may have left meanwhile; without this check the entry would stay for ever.
            if (streams.get(stream.orderId()) != stream) {
                stopFollowing(stream, current);
            }
        }
    }

    @Override
    public void start() {
        running = true;
    }

    /** Ends open streams first; otherwise shutdown would wait for connections that never finish. */
    @Override
    public void stop() {
        running = false;
        streams.values().forEach(OrderStream::close);
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** The highest phase stops first, before the web server starts waiting for requests to end. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
