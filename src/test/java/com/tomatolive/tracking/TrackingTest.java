package com.tomatolive.tracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.common.security.CurrentUser;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.rider.RiderLocations;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

/** Uses real HTTP connections, because streaming cannot be judged from a finished response. */
class TrackingTest extends IntegrationTest {

    private static final Duration PATIENCE = Duration.ofSeconds(10);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TrackingHub hub;
    @Autowired
    private RiderLocations locations;
    @Autowired
    private RestaurantService restaurants;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private JwtEncoder encoder;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<Stream> opened = new ArrayList<>();

    record Event(String name, String data) {

        <T> T read(String path) {
            return JsonPath.read(data, "$." + path);
        }
    }

    /** A minimal event-stream client that collects events as they arrive. */
    private final class Stream implements AutoCloseable {
        final List<Event> events = new CopyOnWriteArrayList<>();
        final List<String> comments = new CopyOnWriteArrayList<>();
        final HttpResponse<java.io.InputStream> response;
        volatile boolean ended;

        Stream(String order, String token) throws Exception {
            response = http.send(HttpRequest.newBuilder(uri(order)).header("Authorization", "Bearer " + token)
                    .header("Accept", "text/event-stream").build(), HttpResponse.BodyHandlers.ofInputStream());
            assertThat(response.statusCode()).isEqualTo(200);
            Thread.ofVirtual().start(this::read);
            opened.add(this);
        }

        private void read() {
            try (var reader = new BufferedReader(new InputStreamReader(response.body()))) {
                String name = null;
                for (String line; (line = reader.readLine()) != null;) {
                    if (line.startsWith("event:")) {
                        name = line.substring(6);
                    } else if (line.startsWith("data:")) {
                        events.add(new Event(name, line.substring(5)));
                    } else if (line.startsWith(":")) {
                        comments.add(line);
                    }
                }
            } catch (IOException e) {
                // Closed by the test.
            }
            ended = true;
        }

        Event await(String name, Predicate<Event> condition) {
            return org.awaitility.Awaitility.await().atMost(PATIENCE).pollInterval(Duration.ofMillis(20)).until(
                    () -> events.stream().filter(e -> e.name().equals(name) && condition.test(e)).findFirst()
                            .orElse(null), e -> e != null);
        }

        List<String> statuses() {
            return events.stream().filter(e -> e.name().equals("status")).<String>map(e -> e.read("status")).toList();
        }

        @Override
        public void close() throws IOException {
            response.body().close();
        }
    }

    @AfterEach
    void closeStreamsAndCheckNothingIsLeftBehind() throws Exception {
        for (Stream stream : opened) {
            stream.close();
        }
        await().atMost(PATIENCE).pollInterval(Duration.ofMillis(100)).untilAsserted(() -> {
            hub.tick();
            assertThat(hub.openStreams()).isZero();
            assertThat(hub.trackedRiders()).isZero();
        });
    }

    @Test
    void customerFollowsAnOrderFromPlacedToDelivered() throws Exception {
        PlacedOrder order = placeOrder();
        Stream stream = new Stream(order.id(), order.actor("customers[0].token"));
        assertThat(stream.response.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/event-stream");
        assertThat(stream.response.headers().firstValue("X-Accel-Buffering")).contains("no");

        Event snapshot = stream.await("snapshot", e -> true);
        assertThat(stream.events.getFirst()).isEqualTo(snapshot);
        assertThat(snapshot.<String>read("order_id")).isEqualTo(order.id());
        assertThat(snapshot.<String>read("status")).isEqualTo("PLACED");
        assertThat(snapshot.<Object>read("location")).isNull();
        assertThat(snapshot.<String>read("eta.unavailable_reason")).isEqualTo("NO_RIDER_ASSIGNED");

        assign(order);
        stream.await("status", e -> e.read("status").equals("READY"));
        // The rider was last seen near the restaurant, so a place and an estimate appear at once.
        stream.await("location", e -> true);
        Event first = stream.await("eta", e -> e.read("eta_seconds") != null);

        ping(order, 28.90);
        stream.await("location", e -> Math.abs(e.<Double>read("lat") - 28.90) < 0.001);
        Event farther = stream.await("eta", e -> seconds(e) > seconds(first) + 1000);
        ping(order, 28.63);
        stream.await("eta", e -> seconds(e) != 0 && seconds(e) < seconds(farther) - 1000);

        move(order, "riders[0]", "PICKED_UP");
        stream.await("status", e -> e.read("status").equals("PICKED_UP"));
        ping(order, 28.62);
        stream.await("location", e -> Math.abs(e.<Double>read("lat") - 28.62) < 0.001);
        move(order, "riders[0]", "DELIVERED");

        await().atMost(PATIENCE).until(() -> stream.ended);
        assertThat(stream.statuses()).containsExactly("ACCEPTED", "READY", "PICKED_UP", "DELIVERED");
        assertThat(stream.events.stream().filter(e -> e.name().equals("snapshot"))).hasSize(1);
    }

    @Test
    void onlyTheCustomerAndAdminsMayFollow() throws Exception {
        PlacedOrder order = placeOrder();
        for (String stranger : List.of("customers[1].token", "restaurants[0].token", "riders[0].token")) {
            HttpResponse<String> refused = tryToTrack(order.id(), order.actor(stranger));
            assertThat(refused.statusCode()).isEqualTo(403);
            assertThat(JsonPath.<String>read(refused.body(), "$.error.code")).isEqualTo("FORBIDDEN");
        }
        assertThat(tryToTrack(order.id(), "garbage").statusCode()).isEqualTo(401);
        assertThat(tryToTrack(UUID.randomUUID().toString(), order.actor("customers[0].token")).statusCode())
                .isEqualTo(404);
        assertThat(hub.openStreams()).isZero();

        String admin = JsonPath.read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@example.com\",\"password\":\"admin-password\"}"))
                .andReturn().getResponse().getContentAsString(), "$.token");
        new Stream(order.id(), admin).await("snapshot", e -> true);
    }

    @Test
    void aSilentRiderMakesTheEtaUnavailableInsteadOfWrong() throws Exception {
        PlacedOrder order = placeOrder();
        assign(order);
        Stream stream = new Stream(order.id(), order.actor("customers[0].token"));
        assertThat(stream.await("snapshot", e -> true).<Integer>read("eta.eta_seconds")).isPositive();

        redis.opsForZSet().add("riders:last-seen", order.actor("riders[0].id"), System.currentTimeMillis() - 60_000);
        hub.tick();

        Event eta = stream.await("eta", e -> true);
        assertThat(eta.<String>read("unavailable_reason")).isEqualTo("RIDER_LOCATION_STALE");
        assertThat(eta.<Object>read("eta_seconds")).isNull();
        assertThat(stream.await("location", e -> true).<Boolean>read("stale")).isTrue();
    }

    @Test
    void reconnectingGivesAFreshSnapshot() throws Exception {
        PlacedOrder order = placeOrder();
        String token = order.actor("customers[0].token");
        try (Stream first = new Stream(order.id(), token)) {
            first.await("snapshot", e -> true);
        }
        assign(order);
        Event snapshot = new Stream(order.id(), token).await("snapshot", e -> true);
        assertThat(snapshot.<String>read("status")).isEqualTo("READY");
        assertThat(snapshot.<Integer>read("eta.eta_seconds")).isPositive();
    }

    @Test
    void aFinishedOrderSendsItsSnapshotAndCloses() throws Exception {
        PlacedOrder order = placeOrder();
        move(order, "customers[0]", "CANCELLED");
        Stream stream = new Stream(order.id(), order.actor("customers[0].token"));
        await().atMost(PATIENCE).until(() -> stream.ended);
        assertThat(stream.events).hasSize(1);
        assertThat(stream.events.getFirst().<String>read("status")).isEqualTo("CANCELLED");
        assertThat(stream.events.getFirst().<String>read("eta.unavailable_reason")).isEqualTo("ORDER_FINISHED");
    }

    @Test
    void severalViewersAllHearAboutAChangeEvenIfItsMessageWasLost() throws Exception {
        PlacedOrder order = placeOrder();
        List<Stream> streams = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Stream stream = new Stream(order.id(), order.actor("customers[0].token"));
            stream.await("snapshot", e -> true);
            streams.add(stream);
        }
        // Two changes written without any event, as if both messages had been lost.
        for (String status : List.of("ACCEPTED", "READY")) {
            jdbc.update("update orders set status = ? where id = ?::uuid", status, order.id());
            jdbc.update("insert into order_status_history (id, order_id, to_status, actor_id, changed_at) "
                    + "values (gen_random_uuid(), ?::uuid, ?, ?::uuid, clock_timestamp())",
                    order.id(), status, order.actor("restaurants[0].id"));
        }
        hub.tick();
        for (Stream stream : streams) {
            stream.await("status", e -> e.read("status").equals("READY"));
            assertThat(stream.statuses()).containsExactly("ACCEPTED", "READY");
            await().atMost(PATIENCE).until(() -> !stream.comments.isEmpty());
        }
    }

    @Test
    void openStreamsPerOrderAreLimited() throws Exception {
        PlacedOrder order = placeOrder();
        String token = order.actor("customers[0].token");
        for (int i = 0; i < 10; i++) {
            new Stream(order.id(), token);
        }
        assertThat(tryToTrack(order.id(), token).statusCode()).isEqualTo(429);
    }

    @Test
    void theStreamEndsWhenTheTokenExpires() throws Exception {
        PlacedOrder order = placeOrder();
        Instant now = Instant.now();
        String shortLived = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), JwtClaimsSet.builder().issuer("tomato-live")
                        .subject(order.actor("customers[0].id")).claim(CurrentUser.ROLE_CLAIM, "CUSTOMER")
                        .issuedAt(now).expiresAt(now.plusSeconds(3)).build())).getTokenValue();
        Stream stream = new Stream(order.id(), shortLived);
        stream.await("snapshot", e -> true);
        await().atMost(PATIENCE).until(() -> stream.ended);
        assertThat(stream.events).hasSize(1);
    }

    /** Pays, prepares and hands the order to its rider through the real workflow. */
    private void assign(PlacedOrder order) throws Exception {
        jdbc.update("update payments set status = 'SUCCEEDED' where order_id = ?::uuid", order.id());
        // Other tests use the same part of the map, so make this the only rider on it.
        redis.delete(List.of("riders:positions", "riders:last-seen"));
        locations.record(Map.of(UUID.fromString(order.actor("riders[0].id")),
                restaurants.location(UUID.fromString(order.actor("restaurants[0].id")))));
        move(order, "restaurants[0]", "ACCEPTED");
        move(order, "restaurants[0]", "READY");
        String path = "/api/riders/" + order.actor("riders[0].id") + "/offers";
        String offer = await().atMost(PATIENCE).pollInterval(Duration.ofMillis(50)).until(() -> {
            List<String> ids = JsonPath.read(mvc.perform(get(path)
                    .header("Authorization", "Bearer " + order.actor("riders[0].token")))
                    .andReturn().getResponse().getContentAsString(), "$.offers[*].offer_id");
            return ids.isEmpty() ? null : ids.getFirst();
        }, id -> id != null);
        assertThat(mvc.perform(post(path + "/" + offer + "/accept")
                .header("Authorization", "Bearer " + order.actor("riders[0].token")))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private void ping(PlacedOrder order, double lat) {
        locations.record(Map.of(UUID.fromString(order.actor("riders[0].id")), new GeoPoint(lat, 77.21)));
    }

    private void move(PlacedOrder order, String actor, String status) throws Exception {
        assertThat(mvc.perform(post("/api/orders/" + order.id() + "/status").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + order.actor(actor + ".token"))
                .content("{\"status\":\"" + status + "\"}")).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private static int seconds(Event eta) {
        Integer value = eta.read("eta_seconds");
        return value == null ? 0 : value;
    }

    private HttpResponse<String> tryToTrack(String order, String token) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(order)).header("Authorization", "Bearer " + token)
                .header("Accept", "text/event-stream").build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String order) {
        return URI.create("http://localhost:" + port + "/api/orders/" + order + "/track");
    }
}
