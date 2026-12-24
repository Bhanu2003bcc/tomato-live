package com.tomatolive.rider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.rider.RiderLocations.NearbyRider;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class RiderLocationTest extends IntegrationTest {

    /** In the future, so the application's own scheduled cleanup never touches these riders. */
    private static final Instant T0 = Instant.now().plus(Duration.ofDays(1));
    private static final double METERS_PER_DEGREE = 111_195;

    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private RiderLocations live;

    /** Random, so riders from other tests are far away. */
    private final GeoPoint centre = new GeoPoint(
            ThreadLocalRandom.current().nextDouble(-60, 60), ThreadLocalRandom.current().nextDouble(-170, 170));

    @ParameterizedTest
    @CsvSource({"0, true", "59999, true", "60000, false", "60001, false"})
    void riderIsOfflineAfterExactlySixtySecondsOfSilence(long silentMillis, boolean online) {
        UUID rider = UUID.randomUUID();
        at(T0).record(Map.of(rider, centre));
        RiderLocations later = at(T0.plusMillis(silentMillis));

        assertThat(later.nearby(centre, 1000)).hasSize(online ? 1 : 0);
        assertThat(later.find(rider).orElseThrow().online()).isEqualTo(online);
        assertThat(later.find(rider).orElseThrow().seenAt()).isEqualTo(Instant.ofEpochMilli(T0.toEpochMilli()));
    }

    @Test
    void aNewPingBringsARiderBackOnlineAtTheNewPlace() {
        UUID rider = UUID.randomUUID();
        at(T0).record(Map.of(rider, centre));
        Instant later = T0.plusSeconds(300);
        assertThat(at(later).nearby(centre, 5000)).isEmpty();

        at(later).record(Map.of(rider, north(2000)));

        assertThat(at(later).nearby(centre, 1000)).isEmpty();
        assertThat(at(later).nearby(centre, 5000)).singleElement()
                .satisfies(found -> assertThat(found.distanceMeters()).isCloseTo(2000, within(5.0)));
    }

    @Test
    void findsOnlineRidersInRadiusNearestFirst() {
        UUID far = UUID.randomUUID();
        UUID near = UUID.randomUUID();
        UUID middle = UUID.randomUUID();
        UUID outside = UUID.randomUUID();
        UUID nearestButSilent = UUID.randomUUID();
        at(T0.minusSeconds(60)).record(Map.of(nearestButSilent, north(10)));
        at(T0).record(Map.of(far, north(4900), near, north(500), middle, north(2000), outside, north(5100)));

        assertThat(at(T0).nearby(centre, 5000)).extracting(NearbyRider::riderId)
                .containsExactly(near, middle, far);
    }

    @Test
    void ridersSilentForTenMinutesAreForgottenAndOthersKept() {
        UUID gone = UUID.randomUUID();
        UUID kept = UUID.randomUUID();
        at(T0).record(Map.of(gone, centre));
        at(T0.plusSeconds(1)).record(Map.of(kept, centre));

        assertThat(at(T0.plus(RiderLocations.FORGET_AFTER)).forgetSilentRiders()).isPositive();

        assertThat(live.find(gone)).isEmpty();
        assertThat(live.find(kept)).isPresent();
        assertThat(redis.opsForZSet().score("riders:positions", gone.toString())).isNull();
    }

    @Test
    void unknownRiderHasNoLocation() {
        assertThat(live.find(UUID.randomUUID())).isEmpty();
    }

    @Test
    void riderReportsOwnLocationOnly() throws Exception {
        String actors = createActors(2, 1, 1);
        String rider = JsonPath.read(actors, "$.riders[0].id");
        String body = "{\"lat\":%s,\"lng\":%s}".formatted(centre.lat(), centre.lng());

        ping(rider, JsonPath.read(actors, "$.riders[0].token"), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.recorded_at").isString());
        assertThat(live.nearby(centre, 100)).extracting(NearbyRider::riderId)
                .containsExactly(UUID.fromString(rider));

        for (String other : List.of("riders[1]", "restaurants[0]", "customers[0]")) {
            ping(rider, JsonPath.read(actors, "$." + other + ".token"), "{\"lat\":1,\"lng\":1}")
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/riders/" + rider + "/location").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        assertThat(live.nearby(centre, 100)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"lat\":91,\"lng\":0}", "{\"lat\":85.1,\"lng\":0}", "{\"lat\":0,\"lng\":-181}",
            "{\"lat\":0}", "{}", "{\"lat\":\"NaN\",\"lng\":0}", "{\"lat\":\"north\",\"lng\":0}"})
    void invalidPingIsRefusedAndThePreviousPositionKept(String body) throws Exception {
        String actors = createActors(1, 0, 0);
        String rider = JsonPath.read(actors, "$.riders[0].id");
        var before = live.find(UUID.fromString(rider));

        ping(rider, JsonPath.read(actors, "$.riders[0].token"), body).andExpect(status().isBadRequest());

        assertThat(before).isPresent();
        assertThat(live.find(UUID.fromString(rider))).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"85, 180", "-85, -180", "0, 0"})
    void extremeButValidPositionsAreStored(double lat, double lng) throws Exception {
        String actors = createActors(1, 0, 0);
        ping(JsonPath.read(actors, "$.riders[0].id"), JsonPath.read(actors, "$.riders[0].token"),
                "{\"lat\":%s,\"lng\":%s}".formatted(lat, lng)).andExpect(status().isOk());
    }

    @Test
    void evaluationRidersStartOnlineNearTheRequestedPoint() throws Exception {
        String actors = createActors(3, 0, 0);
        List<String> ids = JsonPath.read(actors, "$.riders[*].id");
        assertThat(live.nearby(new GeoPoint(28.6139, 77.2090), 2000)).extracting(r -> r.riderId().toString())
                .containsAll(ids);
    }

    private ResultActions ping(String rider, String token, String body) throws Exception {
        return mvc.perform(post("/api/riders/" + rider + "/location").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private GeoPoint north(double meters) {
        return new GeoPoint(centre.lat() + meters / METERS_PER_DEGREE, centre.lng());
    }

    private RiderLocations at(Instant instant) {
        return new RiderLocations(redis, Clock.fixed(instant, ZoneOffset.UTC));
    }
}
