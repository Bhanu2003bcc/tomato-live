package com.tomatolive.rider;

import com.tomatolive.common.geo.GeoPoint;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoLocation;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoSearchCommandArgs;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations.TypedTuple;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.data.redis.domain.geo.Metrics;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Live rider positions, kept only in Redis: a GEO index for "who is near?" and a sorted set of
 * last-seen times for "who is online?". PostgreSQL is never written for a ping.
 */
@Component
public class RiderLocations {

    /** A rider silent for this long is offline. */
    static final Duration OFFLINE_AFTER = Duration.ofSeconds(60);
    /** Offline riders stay known for a while, so tracking can show a last position marked as stale. */
    static final Duration FORGET_AFTER = Duration.ofMinutes(10);

    /** Every ping publishes the rider's ID here. */
    public static final String MOVED_CHANNEL = "riders:moved";

    private static final String POSITIONS = "riders:positions";
    private static final String LAST_SEEN = "riders:last-seen";
    private static final List<String> KEYS = List.of(POSITIONS, LAST_SEEN, MOVED_CHANNEL);

    /** Scripts run atomically, so the two structures never disagree. */
    private static final RedisScript<Long> RECORD = RedisScript.of("""
            for i = 2, #ARGV, 3 do
              redis.call('GEOADD', KEYS[1], ARGV[i], ARGV[i + 1], ARGV[i + 2])
              redis.call('ZADD', KEYS[2], ARGV[1], ARGV[i + 2])
              redis.call('PUBLISH', KEYS[3], ARGV[i + 2])
            end
            return 1
            """, Long.class);
    private static final RedisScript<Long> FORGET = RedisScript.of("""
            local silent = redis.call('ZRANGEBYSCORE', KEYS[2], '-inf', ARGV[1])
            for _, id in ipairs(silent) do
              redis.call('ZREM', KEYS[1], id)
              redis.call('ZREM', KEYS[2], id)
            end
            return #silent
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    RiderLocations(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    public record NearbyRider(UUID riderId, double distanceMeters) {
    }

    public record LastLocation(GeoPoint point, Instant seenAt, boolean online) {
    }

    /** Stores positions stamped with server time; a device's clock is never trusted. */
    public Instant record(Map<UUID, GeoPoint> positions) {
        Instant now = clock.instant();
        if (positions.isEmpty()) {
            return now;
        }
        List<String> args = new ArrayList<>();
        args.add(Long.toString(now.toEpochMilli()));
        positions.forEach((riderId, point) -> {
            args.add(point.lng().toString());
            args.add(point.lat().toString());
            args.add(riderId.toString());
        });
        redis.execute(RECORD, KEYS, args.toArray());
        return now;
    }

    /** Online riders within the radius, nearest first by straight-line distance. */
    public List<NearbyRider> nearby(GeoPoint centre, double radiusMeters) {
        var found = redis.opsForGeo().search(POSITIONS,
                GeoReference.fromCoordinate(centre.lng(), centre.lat()),
                new Distance(radiusMeters, Metrics.METERS),
                GeoSearchCommandArgs.newGeoSearchArgs().includeDistance().sortAscending());
        if (found == null || found.getContent().isEmpty()) {
            return List.of();
        }
        List<GeoResult<GeoLocation<String>>> results = found.getContent();
        List<Double> seen = redis.opsForZSet()
                .score(LAST_SEEN, results.stream().map(r -> (Object) r.getContent().getName()).toArray());
        Instant now = clock.instant();
        List<NearbyRider> online = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            Double lastSeen = seen.get(i);
            if (lastSeen != null && isOnline(Instant.ofEpochMilli(lastSeen.longValue()), now)) {
                online.add(new NearbyRider(UUID.fromString(results.get(i).getContent().getName()),
                        results.get(i).getDistance().getValue()));
            }
        }
        return online;
    }

    public Optional<LastLocation> find(UUID riderId) {
        String id = riderId.toString();
        List<Point> points = redis.opsForGeo().position(POSITIONS, id);
        Double lastSeen = redis.opsForZSet().score(LAST_SEEN, id);
        if (points == null || points.isEmpty() || points.getFirst() == null || lastSeen == null) {
            return Optional.empty();
        }
        Point point = points.getFirst();
        Instant seenAt = Instant.ofEpochMilli(lastSeen.longValue());
        return Optional.of(new LastLocation(
                new GeoPoint(point.getY(), point.getX()), seenAt, isOnline(seenAt, clock.instant())));
    }

    public long countOnline() {
        Long count = redis.opsForZSet().count(LAST_SEEN,
                clock.instant().minus(OFFLINE_AFTER).toEpochMilli() + 1, Double.POSITIVE_INFINITY);
        return count == null ? 0 : count;
    }

    /** Riders seen in the last ten minutes, the latest first. */
    public Map<UUID, LastLocation> recentlySeen(int limit) {
        Instant now = clock.instant();
        Set<TypedTuple<String>> seen = redis.opsForZSet().reverseRangeByScoreWithScores(LAST_SEEN,
                now.minus(FORGET_AFTER).toEpochMilli(), Double.POSITIVE_INFINITY, 0, limit);
        if (seen == null || seen.isEmpty()) {
            return Map.of();
        }
        List<TypedTuple<String>> riders = List.copyOf(seen);
        List<Point> points = redis.opsForGeo()
                .position(POSITIONS, riders.stream().map(TypedTuple::getValue).toArray(String[]::new));
        Map<UUID, LastLocation> found = new LinkedHashMap<>();
        for (int i = 0; i < riders.size(); i++) {
            Point point = points.get(i);
            if (point != null) {
                Instant seenAt = Instant.ofEpochMilli(riders.get(i).getScore().longValue());
                found.put(UUID.fromString(riders.get(i).getValue()), new LastLocation(
                        new GeoPoint(point.getY(), point.getX()), seenAt, isOnline(seenAt, now)));
            }
        }
        return found;
    }

    /** Stops the index growing with riders who went home. */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    long forgetSilentRiders() {
        Long removed = redis.execute(FORGET, KEYS,
                Long.toString(clock.instant().minus(FORGET_AFTER).toEpochMilli()));
        return removed == null ? 0 : removed;
    }

    private static boolean isOnline(Instant seenAt, Instant now) {
        return Duration.between(seenAt, now).compareTo(OFFLINE_AFTER) < 0;
    }
}
