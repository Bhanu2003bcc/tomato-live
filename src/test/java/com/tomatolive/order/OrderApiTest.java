package com.tomatolive.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import com.tomatolive.infrastructure.outbox.Outbox;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.IllegalTransactionStateException;

class OrderApiTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Outbox outbox;

    private String actors;
    private String restaurantId;
    private String soup;
    private String wrap;

    @BeforeEach
    void setUp() throws Exception {
        actors = createActors(1, 2, 2);
        restaurantId = actor("restaurants[0].id");
        String menu = mvc.perform(get("/api/restaurants/" + restaurantId + "/menu")
                .header("Authorization", "Bearer " + customer())).andReturn().getResponse().getContentAsString();
        soup = itemId(menu, "Tomato Soup");
        wrap = itemId(menu, "Paneer Wrap");
    }

    @Test
    void createsAnOrderWithAServerSideTotal() throws Exception {
        String body = """
                {"restaurant_id":"%s","total":1,"status":"DELIVERED",
                 "items":[{"menu_item_id":"%s","quantity":2,"price":0.01},{"menu_item_id":"%s","quantity":1}],
                 "delivery_location":{"lat":28.62,"lng":77.21}}""".formatted(restaurantId, soup, wrap);

        String created = place(customer(), null, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.total").value(350.00))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn().getResponse().getContentAsString();

        view(customer(), id(created)).andExpect(status().isOk()).andExpect(content().json(created));
        assertThat(eventTypes(id(created))).containsExactly("OrderCreated");
        assertThat(historyOf(id(created))).containsExactly("null>PLACED");
    }

    @Test
    void repeatedKeyReturnsTheSameOrder() throws Exception {
        String first = place(customer(), "key-1", order(1)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String reformatted = order(1).replace(":", " : ");
        place(customer(), "key-1", reformatted).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id(first)));
        assertThat(eventTypes(id(first))).containsExactly("OrderCreated");
    }

    @Test
    void repeatedKeyWithADifferentOrderIsRefused() throws Exception {
        place(customer(), "key-1", order(1)).andExpect(status().isCreated());
        place(customer(), "key-1", order(2)).andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(orderCount("customers[0].id")).isEqualTo(1);
    }

    @Test
    void keysBelongToOneCustomerAndAreOptional() throws Exception {
        place(customer(), "key-1", order(1)).andExpect(status().isCreated());
        place(actor("customers[1].token"), "key-1", order(1)).andExpect(status().isCreated());
        place(customer(), null, order(1)).andExpect(status().isCreated());
        place(customer(), null, order(1)).andExpect(status().isCreated());
        assertThat(orderCount("customers[0].id")).isEqualTo(3);
        place(customer(), "has space", order(1)).andExpect(status().isBadRequest());
        place(customer(), "x".repeat(256), order(1)).andExpect(status().isBadRequest());
    }

    @Test
    void parallelRequestsWithOneKeyCreateOneOrder() throws Exception {
        List<MockHttpServletResponse> responses = inParallel(20,
                () -> place(customer(), "race", order(1)).andReturn().getResponse());

        List<Integer> statuses = responses.stream().map(MockHttpServletResponse::getStatus).toList();
        assertThat(Collections.frequency(statuses, 201)).isEqualTo(1);
        assertThat(Collections.frequency(statuses, 200)).isEqualTo(19);
        assertThat(responses.stream().map(OrderApiTest::idOf).distinct()).hasSize(1);
        assertThat(orderCount("customers[0].id")).isEqualTo(1);
        assertThat(eventTypes(idOf(responses.getFirst()))).containsExactly("OrderCreated");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"restaurant_id\":\"R\",\"items\":[],\"delivery_location\":{\"lat\":1,\"lng\":1}}",
            "{\"restaurant_id\":\"R\",\"items\":[null],\"delivery_location\":{\"lat\":1,\"lng\":1}}",
            "{\"restaurant_id\":\"R\",\"items\":[{\"menu_item_id\":\"I\",\"quantity\":0}],\"delivery_location\":{\"lat\":1,\"lng\":1}}",
            "{\"restaurant_id\":\"R\",\"items\":[{\"menu_item_id\":\"I\",\"quantity\":-1}],\"delivery_location\":{\"lat\":1,\"lng\":1}}",
            "{\"restaurant_id\":\"R\",\"items\":[{\"menu_item_id\":\"I\",\"quantity\":1.5}],\"delivery_location\":{\"lat\":1,\"lng\":1}}",
            "{\"restaurant_id\":\"R\",\"items\":[{\"menu_item_id\":\"I\",\"quantity\":1}],\"delivery_location\":{\"lat\":99,\"lng\":1}}",
            "{\"restaurant_id\":\"R\",\"items\":[{\"menu_item_id\":\"R\",\"quantity\":1}],\"delivery_location\":{\"lat\":1,\"lng\":1}}"})
    void invalidOrdersAreRefused(String template) throws Exception {
        place(customer(), null, template.replace("\"R\"", "\"" + restaurantId + "\"")
                .replace("\"I\"", "\"" + soup + "\"")).andExpect(status().isBadRequest());
        assertThat(orderCount("customers[0].id")).isZero();
    }

    @Test
    void itemsMustBelongToTheChosenRestaurant() throws Exception {
        place(customer(), null, order(1).replace(restaurantId, actor("restaurants[1].id")))
                .andExpect(status().isBadRequest());
        place(customer(), null, order(1).replace(restaurantId, UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyCustomersPlaceOrdersAndOnlyThePartiesSeeThem() throws Exception {
        place(actor("restaurants[0].token"), null, order(1)).andExpect(status().isForbidden());
        place(actor("riders[0].token"), null, order(1)).andExpect(status().isForbidden());

        String id = newOrder();
        view(customer(), id).andExpect(status().isOk());
        view(actor("restaurants[0].token"), id).andExpect(status().isOk());
        view(admin(), id).andExpect(status().isOk());
        for (String stranger : List.of("customers[1].token", "restaurants[1].token", "riders[0].token")) {
            view(actor(stranger), id).andExpect(status().isForbidden()).andExpect(jsonPath("$.total").doesNotExist());
            move(actor(stranger), id, "CANCELLED").andExpect(status().isForbidden());
        }
        view(customer(), UUID.randomUUID().toString()).andExpect(status().isNotFound());
        view(customer(), "not-a-uuid").andExpect(status().isBadRequest());
        assertThat(statusOf(id)).isEqualTo("PLACED");
    }

    @Test
    void unpaidOrderCannotBeAccepted() throws Exception {
        String id = newOrder();
        move(actor("restaurants[0].token"), id, "ACCEPTED").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_REQUIRED"));
        assertThat(statusOf(id)).isEqualTo("PLACED");
        assertThat(eventTypes(id)).containsExactly("OrderCreated");
    }

    @Test
    void legalChangeIsRecordedAndIllegalOnesChangeNothing() throws Exception {
        String id = newOrder();
        jdbc.update("update orders set status = 'ACCEPTED' where id = ?::uuid", id);

        move(actor("restaurants[0].token"), id, "READY").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
        move(actor("restaurants[0].token"), id, "ACCEPTED").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ILLEGAL_TRANSITION"));
        move(customer(), id, "DELIVERED").andExpect(status().isConflict());
        move(customer(), id, "COOKED").andExpect(status().isBadRequest());

        assertThat(statusOf(id)).isEqualTo("READY");
        assertThat(historyOf(id)).containsExactly("null>PLACED", "ACCEPTED>READY");
        assertThat(eventTypes(id)).containsExactly("OrderCreated", "OrderReady");
    }

    @Test
    void statusMustBeANameNotANumber() throws Exception {
        String id = newOrder();
        mvc.perform(post("/api/orders/" + id + "/status").header("Authorization", "Bearer " + customer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":5}"))
                .andExpect(status().isBadRequest());
        assertThat(statusOf(id)).isEqualTo("PLACED");
    }

    @ParameterizedTest
    @CsvSource({
            "PLACED, customers, 200", "ACCEPTED, customers, 403", "READY, customers, 403", "PICKED_UP, customers, 409",
            "PLACED, restaurants, 200", "ACCEPTED, restaurants, 200", "READY, restaurants, 403",
            "PLACED, admin, 200", "ACCEPTED, admin, 200", "READY, admin, 200", "PICKED_UP, admin, 409",
            "DELIVERED, admin, 409", "CANCELLED, admin, 409"})
    void cancellationRules(String from, String who, int expected) throws Exception {
        String id = newOrder();
        jdbc.update("update orders set status = ? where id = ?::uuid", from, id);
        move(who.equals("admin") ? admin() : actor(who + "[0].token"), id, "CANCELLED")
                .andExpect(status().is(expected));
        assertThat(statusOf(id)).isEqualTo(expected == 200 ? "CANCELLED" : from);
    }

    @Test
    void parallelCancellationsTakeEffectOnce() throws Exception {
        String id = newOrder();
        List<Integer> statuses = inParallel(12,
                () -> move(customer(), id, "CANCELLED").andReturn().getResponse().getStatus());
        assertThat(Collections.frequency(statuses, 200)).isEqualTo(1);
        assertThat(Collections.frequency(statuses, 409)).isEqualTo(11);
        assertThat(eventTypes(id)).containsExactly("OrderCreated", "OrderCancelled");
    }

    @Test
    void outboxRefusesToRunOutsideATransaction() {
        assertThatThrownBy(() -> outbox.append("Test", UUID.randomUUID(), Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private static <T> List<T> inParallel(int threads, Callable<T> task) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private String newOrder() throws Exception {
        return id(place(customer(), null, order(1)).andReturn().getResponse().getContentAsString());
    }

    private String order(int quantity) {
        return """
                {"restaurant_id":"%s","items":[{"menu_item_id":"%s","quantity":%d}],"delivery_location":{"lat":28.62,"lng":77.21}}"""
                .formatted(restaurantId, soup, quantity);
    }

    private ResultActions place(String token, String key, String body) throws Exception {
        var request = post("/api/orders").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(key == null ? request : request.header("Idempotency-Key", key));
    }

    private ResultActions view(String token, String id) throws Exception {
        return mvc.perform(get("/api/orders/" + id).header("Authorization", "Bearer " + token));
    }

    private ResultActions move(String token, String id, String status) throws Exception {
        return mvc.perform(post("/api/orders/" + id + "/status").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"));
    }

    private String admin() throws Exception {
        return JsonPath.read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@example.com\",\"password\":\"admin-password\"}"))
                .andReturn().getResponse().getContentAsString(), "$.token");
    }

    private String customer() {
        return actor("customers[0].token");
    }

    private String actor(String path) {
        return JsonPath.read(actors, "$." + path);
    }

    private static String itemId(String menu, String name) {
        List<String> ids = JsonPath.read(menu, "$.items[?(@.name=='" + name + "')].id");
        return ids.getFirst();
    }

    private static String id(String json) {
        return JsonPath.read(json, "$.id");
    }

    private static String idOf(MockHttpServletResponse response) {
        try {
            return id(response.getContentAsString());
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private int orderCount(String customerPath) {
        return jdbc.queryForObject("select count(*) from orders where customer_id = ?::uuid",
                Integer.class, actor(customerPath));
    }

    private String statusOf(String id) {
        return jdbc.queryForObject("select status from orders where id = ?::uuid", String.class, id);
    }

    private List<String> eventTypes(String id) {
        return jdbc.queryForList("select event_type from outbox_events where aggregate_id = ?::uuid "
                + "order by created_at", String.class, id);
    }

    private List<String> historyOf(String id) {
        return jdbc.queryForList("select coalesce(from_status, 'null') || '>' || to_status "
                + "from order_status_history where order_id = ?::uuid order by changed_at", String.class, id);
    }
}
