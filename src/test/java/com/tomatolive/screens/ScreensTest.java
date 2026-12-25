package com.tomatolive.screens;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.both;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import com.tomatolive.common.geo.GeoPoint;
import com.tomatolive.rider.RiderLocations;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The read-only lists and details that the web app shows. */
class ScreensTest extends IntegrationTest {

    private static final String ADMIN_LOGIN = "{\"email\":\"admin@example.com\",\"password\":\"admin-password\"}";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RiderLocations locations;

    private Person restaurant;
    private Person customer;
    private String soup;

    private record Person(String id, String token, String name) {
    }

    @BeforeEach
    void aRestaurantWithOneDishAndACustomer() throws Exception {
        restaurant = register("RESTAURANT", "Kitchen " + UUID.randomUUID());
        soup = JsonPath.read(as(restaurant, post("/api/restaurants/" + restaurant.id() + "/menu"),
                "{\"name\":\"Soup\",\"price\":80.50}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        customer = register("CUSTOMER", "Asha");
    }

    // ---- Restaurants ----

    @Test
    void customersFindRestaurantsByNameWithTheirPlaceAndDistance() throws Exception {
        as(customer, get("/api/restaurants").param("q", restaurant.name().toUpperCase())
                .param("lat", "10").param("lng", "20")).andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurants", hasSize(1)))
                .andExpect(jsonPath("$.restaurants[0].id").value(restaurant.id()))
                .andExpect(jsonPath("$.restaurants[0].name").value(restaurant.name()))
                .andExpect(jsonPath("$.restaurants[0].location.lat").value(10.0))
                .andExpect(jsonPath("$.restaurants[0].distance_meters").value(0.0));
        as(customer, get("/api/restaurants").param("q", restaurant.name())).andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurants[0].distance_meters").value(nullValue()));
    }

    @Test
    void oneRestaurantIsFoundByItsId() throws Exception {
        as(customer, get("/api/restaurants/" + restaurant.id())).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(restaurant.name()))
                .andExpect(jsonPath("$.location.lat").value(10.0));
        as(customer, get("/api/restaurants/" + customer.id())).andExpect(status().isNotFound());
        mvc.perform(get("/api/restaurants/" + restaurant.id())).andExpect(status().isUnauthorized());
    }

    @Test
    void nearestRestaurantsComeFirst() throws Exception {
        String group = "Group " + UUID.randomUUID();
        registerRestaurantAt(group + " far", 10.5, 20);
        registerRestaurantAt(group + " near", 10.1, 20);
        as(customer, get("/api/restaurants").param("q", group).param("lat", "10").param("lng", "20"))
                .andExpect(jsonPath("$.restaurants[*].name", contains(group + " near", group + " far")));
    }

    @Test
    void restaurantsAreFoundByDishAndShowTheMatchingDishesFirst() throws Exception {
        String dish = "Dosa " + UUID.randomUUID();
        for (String item : List.of("{\"name\":\"Apple Pie\",\"price\":40}", "{\"name\":\"" + dish + "\",\"price\":120}")) {
            as(restaurant, post("/api/restaurants/" + restaurant.id() + "/menu"), item).andExpect(status().isCreated());
        }
        as(customer, get("/api/restaurants").param("q", dish.toUpperCase())).andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurants[*].name", contains(restaurant.name())))
                .andExpect(jsonPath("$.restaurants[0].dishes", contains(dish, "Apple Pie", "Soup")))
                .andExpect(jsonPath("$.restaurants[0].price_from").value(40.0));
        as(customer, get("/api/restaurants").param("q", restaurant.name()))
                .andExpect(jsonPath("$.restaurants[0].dishes", contains("Apple Pie", dish, "Soup")));
    }

    @Test
    void removedDishesAreNeitherFoundNorShown() throws Exception {
        String dish = "Pizza " + UUID.randomUUID();
        String id = JsonPath.read(body(as(restaurant, post("/api/restaurants/" + restaurant.id() + "/menu"),
                "{\"name\":\"" + dish + "\",\"price\":10}")), "$.id");
        as(restaurant, delete("/api/restaurants/" + restaurant.id() + "/menu/" + id)).andExpect(status().isNoContent());
        as(customer, get("/api/restaurants").param("q", dish)).andExpect(jsonPath("$.restaurants").isEmpty());
        as(customer, get("/api/restaurants").param("q", restaurant.name()))
                .andExpect(jsonPath("$.restaurants[0].dishes", contains("Soup")))
                .andExpect(jsonPath("$.restaurants[0].price_from").value(80.5));
    }

    @Test
    void searchTreatsWildcardsAsPlainText() throws Exception {
        as(customer, get("/api/restaurants").param("q", "%")).andExpect(status().isOk())
                .andExpect(jsonPath("$.restaurants").isEmpty());
    }

    @Test
    void restaurantsWithoutAMenuAndEvaluationOnesAreNotShown() throws Exception {
        Person empty = register("RESTAURANT", "Empty " + UUID.randomUUID());
        as(customer, get("/api/restaurants").param("q", empty.name())).andExpect(jsonPath("$.restaurants").isEmpty());
        createActors(0, 1, 0);
        as(customer, get("/api/restaurants").param("q", "Evaluation restaurant"))
                .andExpect(jsonPath("$.restaurants").isEmpty());
    }

    @Test
    void restaurantsRemoveDishesWithoutChangingPastOrders() throws Exception {
        String order = place(customer);
        String dish = "/api/restaurants/" + restaurant.id() + "/menu/" + soup;
        as(customer, delete(dish)).andExpect(status().isForbidden());
        as(register("RESTAURANT", "Other"), delete(dish)).andExpect(status().isForbidden());
        as(restaurant, delete(dish)).andExpect(status().isNoContent());
        as(restaurant, delete(dish)).andExpect(status().isNotFound());

        as(customer, get("/api/restaurants/" + restaurant.id() + "/menu")).andExpect(jsonPath("$.items").isEmpty());
        as(customer, post("/api/orders"), orderBody()).andExpect(status().isBadRequest());
        details(customer, order).andExpect(jsonPath("$.items[0].name").value("Soup"));
    }

    // ---- Orders ----

    @Test
    void orderDetailsHoldWhatEveryScreenNeeds() throws Exception {
        String order = place(customer);
        details(customer, order).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(order))
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.payment_status").value("PENDING"))
                .andExpect(jsonPath("$.total").value(161.0))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].name").value("Soup"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].unit_price").value(80.5))
                .andExpect(jsonPath("$.restaurant.id").value(restaurant.id()))
                .andExpect(jsonPath("$.restaurant.name").value(restaurant.name()))
                .andExpect(jsonPath("$.restaurant.location.lng").value(20.0))
                .andExpect(jsonPath("$.customer_name").value("Asha"))
                .andExpect(jsonPath("$.rider_name").value(nullValue()))
                .andExpect(jsonPath("$.delivery_location.lat").value(10.01))
                .andExpect(jsonPath("$.history", hasSize(1)))
                .andExpect(jsonPath("$.history[0].status").value("PLACED"))
                .andExpect(jsonPath("$.history[0].changed_at").isNotEmpty())
                .andExpect(jsonPath("$.created_at").isNotEmpty());
    }

    @Test
    void orderDetailsAreRefusedToOthers() throws Exception {
        String order = place(customer);
        details(restaurant, order).andExpect(status().isOk());
        details(admin(), order).andExpect(status().isOk());
        details(register("CUSTOMER", "Mallory"), order).andExpect(status().isForbidden());
        details(register("RESTAURANT", "Mallory's"), order).andExpect(status().isForbidden());
        details(register("RIDER", "Mallory"), order).andExpect(status().isForbidden());
        details(customer, UUID.randomUUID().toString()).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/" + order + "/details")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyoneListsOnlyTheirOwnOrdersNewestFirst() throws Exception {
        String first = place(customer);
        String second = place(customer);
        Person neighbour = register("CUSTOMER", "Neighbour");
        String theirs = place(neighbour);
        Person rider = register("RIDER", "Ravi");
        assign(first, rider, "ACTIVE");

        assertThat(listed(customer, "")).containsExactly(second, first);
        assertThat(listed(neighbour, "")).containsExactly(theirs);
        assertThat(listed(restaurant, "")).containsExactly(theirs, second, first);
        assertThat(listed(rider, "")).containsExactly(first);
        assertThat(listed(register("RIDER", "Idle"), "")).isEmpty();
        assertThat(listed(admin(), "")).startsWith(theirs, second, first);
        details(rider, first).andExpect(status().isOk()).andExpect(jsonPath("$.rider_name").value("Ravi"));
    }

    @Test
    void ordersAreFilteredByStatusAndReadPageByPage() throws Exception {
        List<String> placed = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            placed.addFirst(place(customer));
        }
        jdbc.update("update orders set status = 'CANCELLED' where id = ?::uuid", placed.get(1));

        assertThat(listed(customer, "?status=CANCELLED")).containsExactly(placed.get(1));
        assertThat(listed(customer, "?status=PLACED,ACCEPTED")).hasSize(4);
        String page = body(as(customer, get("/api/orders?limit=2")));
        assertThat(ids(page)).containsExactlyElementsOf(placed.subList(0, 2));
        String next = JsonPath.read(page, "$.next");
        page = body(as(customer, get("/api/orders?limit=3&after=" + next)));
        assertThat(ids(page)).containsExactlyElementsOf(placed.subList(2, 5));
        assertThat(JsonPath.<String>read(page, "$.next")).isNull();

        as(customer, get("/api/orders?status=LOST")).andExpect(status().isBadRequest());
        as(customer, get("/api/orders?limit=101")).andExpect(status().isBadRequest());
        as(customer, get("/api/orders?after=x")).andExpect(status().isBadRequest());
    }

    // ---- Riders ----

    @Test
    void aRiderSeesWhereAnOpenOfferLeadsAndHowLongItLasts() throws Exception {
        String order = place(customer);
        Person rider = register("RIDER", "Ravi");
        String offer = offer(order, rider, 20);
        String path = "/api/riders/" + rider.id() + "/offers/" + offer;
        as(rider, get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.offer_id").value(offer))
                .andExpect(jsonPath("$.order_id").value(order))
                .andExpect(jsonPath("$.restaurant.name").value(restaurant.name()))
                .andExpect(jsonPath("$.delivery_location.lat").value(10.01))
                .andExpect(jsonPath("$.pickup_distance_meters").value(1200.0))
                .andExpect(jsonPath("$.item_count").value(2))
                .andExpect(jsonPath("$.seconds_left", both(greaterThan(15)).and(lessThanOrEqualTo(20))));
        as(register("RIDER", "Other"), get(path)).andExpect(status().isForbidden());
        as(rider, get("/api/riders/" + rider.id() + "/offers/" + UUID.randomUUID())).andExpect(status().isNotFound());

        jdbc.update("update rider_offers set expires_at = now() where id = ?::uuid", offer);
        as(rider, get(path)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OFFER_UNAVAILABLE"));
    }

    // ---- Admin ----

    @Test
    void adminSeesTheLastDayInNumbers() throws Exception {
        Person admin = admin();
        String before = body(as(admin, get("/api/admin/overview")).andExpect(status().isOk()));
        String waiting = place(customer);
        jdbc.update("update orders set status = 'READY', updated_at = now() - interval '5 minutes' where id = ?::uuid",
                waiting);
        String delivered = place(customer);
        jdbc.update("update orders set status = 'DELIVERED' where id = ?::uuid", delivered);
        String old = place(customer);
        jdbc.update("update orders set status = 'DELIVERED', created_at = now() - interval '25 hours' where id = ?::uuid",
                old);
        Person rider = register("RIDER", "Ravi");
        locations.record(Map.of(UUID.fromString(rider.id()), new GeoPoint(10.0, 20.0)));

        String after = body(as(admin, get("/api/admin/overview")));
        assertThat(number(after, "orders.READY") - number(before, "orders.READY")).isEqualTo(1);
        assertThat(number(after, "orders.DELIVERED") - number(before, "orders.DELIVERED")).isEqualTo(1);
        assertThat(number(after, "delivered_total") - number(before, "delivered_total")).isEqualTo(161);
        assertThat(number(after, "waiting_for_rider")).isGreaterThanOrEqualTo(1);
        assertThat(number(after, "longest_wait_seconds")).isGreaterThanOrEqualTo(300);
        assertThat(number(after, "riders_online") - number(before, "riders_online")).isEqualTo(1);
        jdbc.update("update orders set status = 'CANCELLED' where id = ?::uuid", waiting);
    }

    @Test
    void adminSeesRidersOnShift() throws Exception {
        Person rider = register("RIDER", "Ravi");
        Person asleep = register("RIDER", "Asleep");
        locations.record(Map.of(UUID.fromString(rider.id()), new GeoPoint(10.0, 20.0)));
        String mine = "$.riders[?(@.id=='" + rider.id() + "')]";
        as(admin(), get("/api/admin/riders")).andExpect(status().isOk())
                .andExpect(jsonPath("$.riders[*].id", not(hasItem(asleep.id()))))
                .andExpect(jsonPath(mine + ".name", contains("Ravi")))
                .andExpect(jsonPath(mine + ".online", contains(true)))
                .andExpect(jsonPath(mine + ".active", contains(0)))
                .andExpect(jsonPath(mine + ".capacity", contains(2)))
                .andExpect(jsonPath(mine + ".last_seen_at", everyItem(not(nullValue()))));
    }

    @Test
    void adminPagesAreForAdminsOnly() throws Exception {
        for (Person person : List.of(customer, restaurant, register("RIDER", "Ravi"))) {
            as(person, get("/api/admin/overview")).andExpect(status().isForbidden());
            as(person, get("/api/admin/riders")).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/admin/overview")).andExpect(status().isUnauthorized());
    }

    // ---- Helpers ----

    private Person register(String role, String name) throws Exception {
        return register(role, name, 10, 20);
    }

    private void registerRestaurantAt(String name, double lat, double lng) throws Exception {
        Person person = register("RESTAURANT", name, lat, lng);
        as(person, post("/api/restaurants/" + person.id() + "/menu"), "{\"name\":\"Tea\",\"price\":10}")
                .andExpect(status().isCreated());
    }

    private Person register(String role, String name, double lat, double lng) throws Exception {
        String location = role.equals("RESTAURANT") ? ",\"location\":{\"lat\":%s,\"lng\":%s}".formatted(lat, lng) : "";
        String reply = body(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s@example.com","password":"a-long-password","name":"%s","role":"%s"%s}"""
                .formatted(UUID.randomUUID(), name, role, location))).andExpect(status().isCreated()));
        return new Person(JsonPath.read(reply, "$.id"), JsonPath.read(reply, "$.token"), name);
    }

    private Person admin() throws Exception {
        String reply = body(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(ADMIN_LOGIN)).andExpect(status().isOk()));
        return new Person(JsonPath.read(reply, "$.id"), JsonPath.read(reply, "$.token"), "Admin");
    }

    @Test
    void ordersAreFilteredByPayment() throws Exception {
        String paid = place(customer);
        String unpaid = place(customer);
        jdbc.update("update payments set status = 'SUCCEEDED' where order_id = ?::uuid", paid);
        assertThat(listed(restaurant, "?paid=true")).containsExactly(paid);
        assertThat(listed(restaurant, "?paid=false")).containsExactly(unpaid);
        assertThat(listed(restaurant, "")).containsExactly(unpaid, paid);
    }

    private String orderBody() {
        return """
                {"restaurant_id":"%s","items":[{"menu_item_id":"%s","quantity":2}],
                 "delivery_location":{"lat":10.01,"lng":20}}""".formatted(restaurant.id(), soup);
    }

    private String place(Person person) throws Exception {
        return JsonPath.read(body(as(person, post("/api/orders"), orderBody()).andExpect(status().isCreated())), "$.id");
    }

    private ResultActions details(Person person, String order) throws Exception {
        return as(person, get("/api/orders/" + order + "/details"));
    }

    /** Keeps the rider's counters right, because the application's own jobs also see this offer. */
    private String offer(String order, Person rider, int secondsLeft) {
        jdbc.update("update riders set reserved = reserved + 1 where id = ?::uuid", rider.id());
        return jdbc.queryForObject("""
                insert into rider_offers (id, order_id, rider_id, status, distance_meters, created_at, expires_at)
                values (gen_random_uuid(), ?::uuid, ?::uuid, 'PENDING', 1200, now(), now() + make_interval(secs => ?))
                returning id""", String.class, order, rider.id(), secondsLeft);
    }

    private void assign(String order, Person rider, String status) {
        String offer = offer(order, rider, 30);
        jdbc.update("update rider_offers set status = 'ACCEPTED', resolved_at = now() where id = ?::uuid", offer);
        jdbc.update("""
                insert into rider_assignments (id, order_id, rider_id, offer_id, status, created_at)
                values (gen_random_uuid(), ?::uuid, ?::uuid, ?::uuid, ?, now())""", order, rider.id(), offer, status);
        jdbc.update("update riders set active = active + 1, reserved = reserved - 1 where id = ?::uuid", rider.id());
    }

    private List<String> listed(Person person, String query) throws Exception {
        return ids(body(as(person, get("/api/orders" + query)).andExpect(status().isOk())));
    }

    private static List<String> ids(String page) {
        return JsonPath.read(page, "$.orders[*].id");
    }

    private static double number(String json, String path) {
        return JsonPath.<Number>read(json, "$." + path).doubleValue();
    }

    private ResultActions as(Person person, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + person.token()));
    }

    private ResultActions as(Person person, MockHttpServletRequestBuilder request, String json) throws Exception {
        return as(person, request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }
}
