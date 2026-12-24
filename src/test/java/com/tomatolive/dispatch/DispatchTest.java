package com.tomatolive.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.dispatch.DispatchStore.Offer;
import com.tomatolive.infrastructure.outbox.EventMessaging;
import com.tomatolive.restaurant.RestaurantService;
import com.tomatolive.rider.RiderLocations;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Runs against real PostgreSQL, Redis and RabbitMQ, with the application's own workers active. */
class DispatchTest extends IntegrationTest {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final double METERS_PER_DEGREE = 111_195;

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DispatchService dispatch;
    @Autowired
    private DispatchStore store;
    @Autowired
    private RestaurantService restaurants;
    @Autowired
    private RiderLocations locations;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private RabbitTemplate rabbit;

    private String actors;
    private String restaurantId;
    private String itemId;

    @AfterEach
    void countersAlwaysMatchOffersAndAssignments() {
        assertThat(store.ridersWithWrongCounters()).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from riders where active + reserved > capacity",
                Integer.class)).isZero();
    }

    @Test
    void deliversAnOrderFromReadyToDelivered() throws Exception {
        scene(2, 1);
        ridersAt(1000, 2000);
        String order = place();
        jdbc.update("update payments set status = 'SUCCEEDED' where order_id = ?::uuid", order);
        move(restaurant(), order, "ACCEPTED").andExpect(status().isOk());
        move(restaurant(), order, "READY").andExpect(status().isOk());

        String offer = awaitOffer(0, order);
        offers(0).andExpect(content().json("""
                {"offers":[{"offer_id":"%s","order_id":"%s"}]}""".formatted(offer, order), JsonCompareMode.STRICT));
        offers(1).andExpect(jsonPath("$.offers").isEmpty());
        move(rider(0), order, "PICKED_UP").andExpect(status().isForbidden());

        accept(0, offer).andExpect(status().isOk())
                .andExpect(jsonPath("$.order_id").value(order)).andExpect(jsonPath("$.status").value("ACCEPTED"));
        assertThat(load(0)).isEqualTo("active=1 reserved=0");
        offers(0).andExpect(jsonPath("$.offers").isEmpty());
        move(rider(1), order, "PICKED_UP").andExpect(status().isForbidden());

        move(rider(0), order, "PICKED_UP").andExpect(status().isOk());
        move(rider(0), order, "DELIVERED").andExpect(status().isOk());
        assertThat(load(0)).isEqualTo("active=0 reserved=0");
        call(get("/api/orders/" + order), rider(0)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
    }

    @Test
    void picksTheNearestRiderWhoIsOnlineInRadiusAndHasRoom() throws Exception {
        scene(4, 1);
        ridersAt(100, 200, 300, 5200);
        String filler = readyOrder();
        dispatch.dispatch(UUID.fromString(filler));
        assertThat(offeredTo(filler)).containsExactly(0);
        redis.opsForZSet().add("riders:last-seen", riderId(1), System.currentTimeMillis() - 60_000);

        // The nearest is now full, the second silent, the third suitable, the fourth beyond 5 km.
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        assertThat(offeredTo(order)).containsExactly(2);

        String third = readyOrder();
        dispatch.dispatch(UUID.fromString(third));
        assertThat(offeredTo(third)).isEmpty();
        assertThat(retries(third)).isEqualTo(1);
    }

    @Test
    void offerLastsThirtySecondsThenGoesToTheNextRider() throws Exception {
        scene(2, 1);
        ridersAt(1000, 2000);
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        String offer = awaitOffer(0, order);
        assertThat(jdbc.queryForObject("select extract(epoch from expires_at - created_at)::int from rider_offers "
                + "where id = ?::uuid", Integer.class, offer)).isEqualTo(30);

        jdbc.update("update rider_offers set expires_at = clock_timestamp() where id = ?::uuid", offer);
        accept(0, offer).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OFFER_UNAVAILABLE"));
        offers(0).andExpect(jsonPath("$.offers").isEmpty());

        String second = awaitOffer(1, order);
        assertThat(load(0)).isEqualTo("active=0 reserved=0");
        accept(1, second).andExpect(status().isOk());
    }

    @Test
    void rejectionGoesToTheNextRiderAtOnce() throws Exception {
        scene(2, 1);
        ridersAt(1000, 2000);
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        String offer = awaitOffer(0, order);

        answer(0, offer, "reject").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        answer(0, offer, "reject").andExpect(status().isConflict());
        accept(0, offer).andExpect(status().isConflict());

        awaitOffer(1, order);
        assertThat(load(0)).isEqualTo("active=0 reserved=0");
    }

    @Test
    void waitsForARiderWhenNoneIsAvailable() throws Exception {
        scene(1, 1);
        ridersAt(50_000);
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        assertThat(offeredTo(order)).isEmpty();

        ridersAt(1000);
        awaitOffer(0, order);
        assertThat(retries(order)).isZero();
        // Kept with the offer, so a slow search can still be explained later.
        assertThat(jdbc.queryForObject("SELECT failed_searches FROM rider_offers WHERE order_id = ?::uuid",
                Integer.class, order)).isPositive();
    }

    @Test
    void ridersCannotSeeOrAnswerEachOthersOffers() throws Exception {
        scene(2, 1);
        ridersAt(1000, 2000);
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        String offer = awaitOffer(0, order);

        call(post("/api/riders/" + riderId(1) + "/offers/" + offer + "/accept"), rider(1))
                .andExpect(status().isNotFound());
        call(post("/api/riders/" + riderId(0) + "/offers/" + offer + "/accept"), rider(1))
                .andExpect(status().isForbidden());
        call(get("/api/riders/" + riderId(0) + "/offers"), rider(1)).andExpect(status().isForbidden());
        call(get("/api/riders/" + riderId(0) + "/offers"), restaurant()).andExpect(status().isForbidden());
        accept(0, UUID.randomUUID().toString()).andExpect(status().isNotFound());
        accept(0, offer).andExpect(status().isOk());
    }

    @Test
    void cancellingClosesTheOfferOrAssignment() throws Exception {
        scene(1, 2);
        ridersAt(1000);
        String offered = readyOrder();
        String assigned = readyOrder();
        dispatch.dispatch(UUID.fromString(offered));
        dispatch.dispatch(UUID.fromString(assigned));
        String offer = awaitOffer(0, offered);
        accept(0, awaitOffer(0, assigned)).andExpect(status().isOk());
        assertThat(load(0)).isEqualTo("active=1 reserved=1");

        String admin = admin();
        move(admin, offered, "CANCELLED").andExpect(status().isOk());
        move(admin, assigned, "CANCELLED").andExpect(status().isOk());

        assertThat(load(0)).isEqualTo("active=0 reserved=0");
        accept(0, offer).andExpect(status().isConflict());
        move(rider(0), assigned, "PICKED_UP").andExpect(status().isForbidden());
        dispatch.dispatch(UUID.fromString(offered));
        assertThat(offeredTo(offered)).isEmpty();
    }

    // ---- Races ----

    @Test
    void manyWorkersOnOneOrderCreateOneOffer() throws Exception {
        scene(5, 1);
        ridersAt(100, 200, 300, 400, 500);
        UUID order = UUID.fromString(readyOrder());
        inParallel(Collections.nCopies(12, () -> {
            dispatch.dispatch(order);
            return null;
        }));
        assertThat(jdbc.queryForObject("select count(*) from rider_offers where order_id = ?", Integer.class, order))
                .isEqualTo(1);
    }

    @Test
    void manyOrdersCompetingForOneSlotReserveItOnce() throws Exception {
        scene(1, 1);
        ridersAt(100);
        List<Callable<Void>> calls = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            UUID order = UUID.fromString(readyOrder());
            calls.add(() -> {
                dispatch.dispatch(order);
                return null;
            });
        }
        inParallel(calls);
        assertThat(load(0)).isEqualTo("active=0 reserved=1");
        assertThat(jdbc.queryForObject("select count(*) from rider_offers where rider_id = ?::uuid",
                Integer.class, riderId(0))).isEqualTo(1);
    }

    @Test
    void simultaneousAcceptsSucceedOnce() throws Exception {
        scene(1, 5);
        ridersAt(100);
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        String offer = awaitOffer(0, order);
        List<Integer> statuses = inParallel(Collections.nCopies(12, () -> statusOf(accept(0, offer))));
        assertThat(Collections.frequency(statuses, 200)).isEqualTo(1);
        assertThat(Collections.frequency(statuses, 409)).isEqualTo(11);
        assertThat(load(0)).isEqualTo("active=1 reserved=0");
    }

    @Test
    void acceptRacingWithExpiryHasExactlyOneOutcome() throws Exception {
        scene(1, 50);
        ridersAt(100);
        int accepted = 0;
        for (int round = 0; round < 25; round++) {
            String order = readyOrder();
            dispatch.dispatch(UUID.fromString(order));
            String id = awaitOffer(0, order);
            Offer offer = store.findOffer(UUID.fromString(id)).orElseThrow();
            jdbc.update("update rider_offers set expires_at = clock_timestamp() + make_interval(secs => ?) "
                    + "where id = ?::uuid", ThreadLocalRandom.current().nextDouble(0.012), id);
            List<Boolean> won = inParallel(List.of(
                    () -> statusOf(accept(0, id)) == 200,
                    () -> expireUntilResolved(offer),
                    () -> expireUntilResolved(offer)));

            boolean wasAccepted = won.getFirst();
            accepted += wasAccepted ? 1 : 0;
            assertThat(offerStatus(id)).isEqualTo(wasAccepted ? "ACCEPTED" : "EXPIRED");
            assertThat(activeRiders(order)).isEqualTo(wasAccepted ? 1 : 0);
            if (wasAccepted) {
                assertThat(won.subList(1, 3)).containsOnly(false);
            }
        }
        // Shows whether the timing really produced both outcomes.
        System.out.println("accept/expiry race: accepted " + accepted + " of 25");
    }

    @Test
    void acceptRacingWithCancellationNeverLeavesARiderOnACancelledOrder() throws Exception {
        scene(1, 50);
        ridersAt(100);
        String admin = admin();
        for (int round = 0; round < 15; round++) {
            String order = readyOrder();
            dispatch.dispatch(UUID.fromString(order));
            String offer = awaitOffer(0, order);
            List<Integer> statuses = inParallel(List.of(
                    () -> statusOf(accept(0, offer)), () -> statusOf(move(admin, order, "CANCELLED"))));
            assertThat(statuses.get(1)).isEqualTo(200);
            assertThat(activeRiders(order)).isZero();
        }
        assertThat(load(0)).isEqualTo("active=0 reserved=0");
    }

    @Test
    void busyRidersDeliverEveryOrderWithoutOverbooking() throws Exception {
        int riders = 6;
        int orders = 24;
        scene(riders, 2);
        ridersAt(100, 200, 300, 400, 500, 600);
        List<String> all = new ArrayList<>();
        for (int i = 0; i < orders; i++) {
            all.add(readyOrder());
        }
        String ids = "{" + String.join(",", all) + "}";
        List<Callable<Void>> work = new ArrayList<>();
        all.forEach(order -> work.add(() -> {
            dispatch.dispatch(UUID.fromString(order));
            return null;
        }));
        for (int i = 0; i < riders; i++) {
            int rider = i;
            work.add(() -> {
                await().atMost(Duration.ofSeconds(45)).pollInterval(Duration.ofMillis(50)).until(() -> {
                    workThroughOffers(rider);
                    return jdbc.queryForObject("select count(*) from orders where id = any(?::uuid[]) "
                            + "and status = 'DELIVERED'", Integer.class, ids) == orders;
                });
                return null;
            });
        }
        inParallel(work);
        assertThat(jdbc.queryForObject("select count(*) from rider_assignments where order_id = any(?::uuid[])",
                Integer.class, ids)).isEqualTo(orders);
    }

    /** Declines about one offer in ten and delivers the rest. */
    private void workThroughOffers(int rider) throws Exception {
        List<String> open = JsonPath.read(
                offers(rider).andReturn().getResponse().getContentAsString(), "$.offers[*].offer_id");
        for (String offer : open) {
            if (ThreadLocalRandom.current().nextInt(10) == 0) {
                answer(rider, offer, "reject");
            } else if (statusOf(accept(rider, offer)) == 200) {
                String order = store.findOffer(UUID.fromString(offer)).orElseThrow().orderId().toString();
                move(rider(rider), order, "PICKED_UP").andExpect(status().isOk());
                move(rider(rider), order, "DELIVERED").andExpect(status().isOk());
            }
        }
    }

    // ---- Messaging and recovery ----

    @Test
    void duplicateAndPoisonMessagesAreHarmless() throws Exception {
        scene(3, 5);
        ridersAt(100, 200, 300);
        String order = readyOrder();
        long deadBefore = deadLetters();
        rabbit.convertAndSend(EventMessaging.EXCHANGE, DispatchMessaging.REQUESTED, "not json");
        for (int i = 0; i < 10; i++) {
            rabbit.convertAndSend(EventMessaging.EXCHANGE, DispatchMessaging.REQUESTED, """
                    {"event_id":"%s","event_type":"DispatchRequested","version":1,"aggregate_id":"%s"}"""
                    .formatted(UUID.randomUUID(), order).getBytes());
        }
        awaitOffer(0, order);
        await().atMost(PATIENCE).until(() -> deadLetters() == deadBefore + 1);
        assertThat(offeredTo(order)).containsExactly(0);
    }

    @Test
    void eventClaimedByACrashedPublisherIsStillSent() throws Exception {
        scene(1, 1);
        ridersAt(100);
        String order = readyOrder();
        UUID event = UUID.randomUUID();
        // What a publisher leaves behind if it dies after claiming the event.
        jdbc.update("""
                insert into outbox_events (id, aggregate_id, event_type, version, payload, created_at, claimed_until)
                values (?, ?::uuid, 'DispatchRequested', 1, '{}', now(), now() + interval '1 second')""", event, order);
        awaitOffer(0, order);
        await().atMost(PATIENCE).until(() -> jdbc.queryForObject(
                "select published_at is not null from outbox_events where id = ?", Boolean.class, event));
    }

    @Test
    void readyOrderWhoseMessageWasLostIsPickedUpAgain() throws Exception {
        scene(1, 1);
        ridersAt(100);
        String order = readyOrder();
        assertThat(store.adoptForgottenOrders(Duration.ofSeconds(60))).doesNotContain(UUID.fromString(order));
        jdbc.update("update orders set updated_at = now() - interval '61 seconds' where id = ?::uuid", order);
        store.adoptForgottenOrders(Duration.ofSeconds(60));
        awaitOffer(0, order);
    }

    @Test
    void databaseItselfRefusesOverbookingAndASecondRider() throws Exception {
        scene(2, 1);
        ridersAt(100, 200);
        String order = readyOrder();
        dispatch.dispatch(UUID.fromString(order));
        accept(0, awaitOffer(0, order)).andExpect(status().isOk());
        // A second, already answered offer gives the direct insert below a free offer ID to point at.
        UUID other = UUID.randomUUID();
        jdbc.update("""
                insert into rider_offers (id, order_id, rider_id, status, distance_meters, created_at, expires_at)
                values (?, ?::uuid, ?::uuid, 'REJECTED', 1, now(), now())""", other, order, riderId(1));

        assertThatThrownBy(() -> jdbc.update("update riders set reserved = 1 where id = ?::uuid", riderId(0)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("riders_within_capacity");
        assertThatThrownBy(() -> jdbc.update("""
                insert into rider_assignments (id, order_id, rider_id, offer_id, status, created_at)
                values (gen_random_uuid(), ?::uuid, ?::uuid, ?, 'ACTIVE', now())""", order, riderId(1), other))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("rider_assignments_one_active_per_order");
    }

    // ---- Helpers ----

    /** A restaurant and riders at a random place, so riders from other tests are never in range. */
    private void scene(int riders, int capacity) throws Exception {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        actors = mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content("""
                {"riders":%d,"restaurants":1,"customers":1,"near":{"lat":%s,"lng":%s},"rider_capacity":%d}"""
                .formatted(riders, random.nextDouble(-60, 20), random.nextDouble(-170, 70), capacity)))
                .andReturn().getResponse().getContentAsString();
        restaurantId = read("restaurants[0].id");
        itemId = JsonPath.read(call(get("/api/restaurants/" + restaurantId + "/menu"), read("customers[0].token"))
                .andReturn().getResponse().getContentAsString(), "$.items[0].id");
    }

    /** Puts rider i at the given distance north of the restaurant. */
    private void ridersAt(double... meters) {
        GeoPoint restaurant = restaurants.location(UUID.fromString(restaurantId));
        Map<UUID, GeoPoint> positions = new LinkedHashMap<>();
        for (int i = 0; i < meters.length; i++) {
            positions.put(UUID.fromString(riderId(i)),
                    new GeoPoint(restaurant.lat() + meters[i] / METERS_PER_DEGREE, restaurant.lng()));
        }
        locations.record(positions);
    }

    private String place() throws Exception {
        return JsonPath.read(call(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content("""
                {"restaurant_id":"%s","items":[{"menu_item_id":"%s","quantity":1}],"delivery_location":{"lat":1,"lng":1}}"""
                .formatted(restaurantId, itemId)), read("customers[0].token"))
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** READY without an event, so each test decides when dispatch happens. */
    private String readyOrder() throws Exception {
        String order = place();
        jdbc.update("update orders set status = 'READY' where id = ?::uuid", order);
        return order;
    }

    private String awaitOffer(int rider, String order) {
        return await().atMost(PATIENCE).pollInterval(Duration.ofMillis(20)).until(() -> {
            List<String> ids = JsonPath.read(offers(rider).andReturn().getResponse().getContentAsString(),
                    "$.offers[?(@.order_id=='" + order + "')].offer_id");
            return ids.isEmpty() ? null : ids.getFirst();
        }, id -> id != null);
    }

    private boolean expireUntilResolved(Offer offer) {
        while (offerStatus(offer.id().toString()).equals("PENDING")) {
            if (dispatch.expire(offer)) {
                return true;
            }
        }
        return false;
    }

    private String offerStatus(String offer) {
        return jdbc.queryForObject("select status from rider_offers where id = ?::uuid", String.class, offer);
    }

    /** Indexes of the riders with a pending offer for the order. */
    private List<Integer> offeredTo(String order) {
        List<String> riders = JsonPath.read(actors, "$.riders[*].id");
        return jdbc.queryForList("select rider_id::text from rider_offers where order_id = ?::uuid "
                + "and status = 'PENDING'", String.class, order).stream().map(riders::indexOf).toList();
    }

    private int activeRiders(String order) {
        return jdbc.queryForObject("select count(*) from rider_assignments where order_id = ?::uuid "
                + "and status = 'ACTIVE'", Integer.class, order);
    }

    private int retries(String order) {
        return jdbc.queryForObject("select count(*) from dispatch_retries where order_id = ?::uuid",
                Integer.class, order);
    }

    private String load(int rider) {
        return jdbc.queryForObject("select 'active=' || active || ' reserved=' || reserved from riders "
                + "where id = ?::uuid", String.class, riderId(rider));
    }

    private long deadLetters() {
        return rabbit.execute(channel -> channel.messageCount(DispatchMessaging.DEAD_QUEUE));
    }

    private ResultActions offers(int rider) throws Exception {
        return call(get("/api/riders/" + riderId(rider) + "/offers"), rider(rider));
    }

    private ResultActions accept(int rider, String offer) throws Exception {
        return answer(rider, offer, "accept");
    }

    private ResultActions answer(int rider, String offer, String action) throws Exception {
        return call(post("/api/riders/" + riderId(rider) + "/offers/" + offer + "/" + action), rider(rider));
    }

    private ResultActions move(String token, String order, String status) throws Exception {
        return call(post("/api/orders/" + order + "/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + status + "\"}"), token);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private static int statusOf(ResultActions result) {
        return result.andReturn().getResponse().getStatus();
    }

    private String admin() throws Exception {
        return JsonPath.read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@example.com\",\"password\":\"admin-password\"}"))
                .andReturn().getResponse().getContentAsString(), "$.token");
    }

    private String restaurant() {
        return read("restaurants[0].token");
    }

    private String rider(int i) {
        return read("riders[" + i + "].token");
    }

    private String riderId(int i) {
        return read("riders[" + i + "].id");
    }

    private String read(String path) {
        return JsonPath.read(actors, "$." + path);
    }
}
