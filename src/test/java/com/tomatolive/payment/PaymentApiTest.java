package com.tomatolive.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import com.tomatolive.IntegrationTest;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

class PaymentApiTest extends IntegrationTest {

    private static final String SECRET = "test-webhook-secret";

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JsonMapper json;

    @Test
    void successfulPaymentOpensTheGateToAcceptance() throws Exception {
        PlacedOrder order = placeOrder();
        move(order, "restaurants[0].token", "ACCEPTED").andExpect(status().isConflict());

        send(event(id(), "payment.succeeded", order.id(), order.total())).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("PROCESSED"));

        assertThat(payment(order)).isEqualTo("SUCCEEDED");
        move(order, "restaurants[0].token", "ACCEPTED").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        assertThat(events(order)).containsExactly("OrderCreated", "PaymentSucceeded", "OrderAccepted");
    }

    @Test
    void signatureCoversTheExactBytesWhateverTheFormatting() throws Exception {
        PlacedOrder order = placeOrder();
        String odd = "\n{ \"type\" : \"payment.succeeded\",\t\"extra\":\"é\", \"id\":\"" + id() + "\",\r\n \"data\":{\"amount\":"
                + order.total().setScale(1) + " , \"order_id\":\"" + order.id() + "\"} }  ";
        String signature = sign(odd, Instant.now());
        send(odd.strip(), signature).andExpect(status().isUnauthorized());
        assertThat(payment(order)).isEqualTo("PENDING");
        send(odd, signature).andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("SUCCEEDED");
    }

    @Test
    void badSignaturesChangeNothing() throws Exception {
        PlacedOrder order = placeOrder();
        String body = event(id(), "payment.succeeded", order.id(), order.total());
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        send(body, sign(body, Instant.now(), "another-secret")).andExpect(status().isUnauthorized());
        send(body, sign(body, Instant.now().minusSeconds(330))).andExpect(status().isUnauthorized());
        send(body, sign(body, Instant.now().plusSeconds(330))).andExpect(status().isUnauthorized());
        assertThat(payment(order)).isEqualTo("PENDING");
        assertThat(events(order)).containsExactly("OrderCreated");
    }

    @Test
    void repeatedEventHasOneEffect() throws Exception {
        PlacedOrder order = placeOrder();
        String body = event(id(), "payment.succeeded", order.id(), order.total());
        send(body).andExpect(jsonPath("$.result").value("PROCESSED"));
        send(body).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("DUPLICATE"));
        send(event(id(), "payment.succeeded", order.id(), order.total()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(events(order)).containsExactly("OrderCreated", "PaymentSucceeded");
    }

    @Test
    void parallelDeliveriesHaveOneEffect() throws Exception {
        PlacedOrder order = placeOrder();
        String same = event(id(), "payment.succeeded", order.id(), order.total());
        List<Callable<String>> calls = new ArrayList<>(Collections.nCopies(10, () -> result(same)));
        for (int i = 0; i < 5; i++) {
            calls.add(() -> result(event(id(), "payment.succeeded", order.id(), order.total())));
        }
        List<String> results = inParallel(calls);
        assertThat(Collections.frequency(results, "PROCESSED")).isEqualTo(1);
        assertThat(events(order)).containsExactly("OrderCreated", "PaymentSucceeded");
    }

    @Test
    void wrongAmountIsRefusedAndACorrectedDeliveryStillWorks() throws Exception {
        PlacedOrder order = placeOrder();
        String eventId = id();
        for (String wrong : List.of("0.01", "-1", "1e400")) {
            send(event(eventId, "payment.succeeded", order.id(), new BigDecimal(wrong))).andExpect(status().is(422))
                    .andExpect(jsonPath("$.error.code").value("AMOUNT_MISMATCH"));
        }
        assertThat(payment(order)).isEqualTo("PENDING");
        send(event(eventId, "payment.succeeded", order.id(), order.total())).andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("SUCCEEDED");
    }

    @Test
    void failureThenSuccessIsHonouredButNotTheReverse() throws Exception {
        PlacedOrder order = placeOrder();
        send(event(id(), "payment.failed", order.id(), order.total())).andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("FAILED");
        move(order, "restaurants[0].token", "ACCEPTED").andExpect(status().isConflict());
        send(event(id(), "payment.succeeded", order.id(), order.total())).andExpect(status().isOk());
        send(event(id(), "payment.failed", order.id(), order.total()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(payment(order)).isEqualTo("SUCCEEDED");
    }

    @Test
    void cancellingAPaidOrderRefundsIt() throws Exception {
        PlacedOrder order = placeOrder();
        send(event(id(), "payment.succeeded", order.id(), order.total()));
        move(order, "customers[0].token", "CANCELLED").andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("REFUNDED");
        assertThat(events(order)).contains("PaymentRefunded", "OrderCancelled");
    }

    @Test
    void payingACancelledOrderRefundsIt() throws Exception {
        PlacedOrder order = placeOrder();
        move(order, "customers[0].token", "CANCELLED").andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("PENDING");
        send(event(id(), "payment.succeeded", order.id(), order.total())).andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("REFUNDED");
    }

    @Test
    void cancellationRacingWithPaymentNeverKeepsTheMoney() throws Exception {
        for (int round = 0; round < 15; round++) {
            PlacedOrder order = placeOrder();
            inParallel(List.of(
                    () -> result(event(id(), "payment.succeeded", order.id(), order.total())),
                    () -> String.valueOf(move(order, "customers[0].token", "CANCELLED")
                            .andReturn().getResponse().getStatus())));
            assertThat(payment(order)).isEqualTo("REFUNDED");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "null", "[]", "{}", "{\"id\":\"e\"}", "{\"id\":\" \",\"type\":\"payment.succeeded\"}",
            "{\"id\":\"e\",\"type\":\"payment.succeeded\"}", "{\"id\":\"e\",\"type\":\"payment.succeeded\",\"data\":{}}"})
    void malformedSignedEventsAreBadRequests(String body) throws Exception {
        send(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    void unknownOrdersTypesAndOversizedBodies() throws Exception {
        send(event(id(), "payment.succeeded", UUID.randomUUID().toString(), BigDecimal.ONE)).andExpect(status().isNotFound());
        send(event(id(), "payment.succeeded", "order-1", BigDecimal.ONE)).andExpect(status().isNotFound());
        send("{\"id\":\"" + id() + "\",\"type\":\"customer.created\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("IGNORED"));
        send(" ".repeat(70_000)).andExpect(status().isBadRequest());
    }

    /** Captures what the mock provider really sends over HTTP, then delivers it to the webhook. */
    @Test
    void mockProviderSendsAnEventTheWebhookAccepts() throws Exception {
        PlacedOrder order = placeOrder();
        List<String> captured = Collections.synchronizedList(new ArrayList<>());
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/hook", exchange -> {
            captured.add(exchange.getRequestHeaders().getFirst("X-Signature"));
            captured.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            var properties = new PaymentProperties(SECRET, Duration.ofMinutes(5),
                    URI.create("http://localhost:" + server.getAddress().getPort() + "/hook"));
            new MockPaymentProvider(properties, new WebhookSignature(properties, Clock.systemUTC()), json)
                    .report(UUID.fromString(order.id()), order.total(), true);
        } finally {
            server.stop(0);
        }
        send(captured.get(1), captured.get(0)).andExpect(status().isOk());
        assertThat(payment(order)).isEqualTo("SUCCEEDED");
    }

    @Test
    void onlyTheOrdersCustomerCanUseTheMockProvider() throws Exception {
        PlacedOrder order = placeOrder();
        for (String stranger : List.of("customers[1].token", "restaurants[0].token", "riders[0].token")) {
            mvc.perform(post("/api/payments/mock/" + order.id()).contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + order.actor(stranger)).content("{\"succeed\":true}"))
                    .andExpect(status().isForbidden());
        }
    }

    private static <T> List<T> inParallel(List<Callable<T>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(calls.size())) {
            List<Future<T>> futures = calls.stream().map(call -> pool.submit(() -> {
                start.await();
                return call.call();
            })).toList();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private String result(String body) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(
                send(body).andReturn().getResponse().getContentAsString(), "$.result");
    }

    private ResultActions send(String body) throws Exception {
        return send(body, sign(body, Instant.now()));
    }

    private ResultActions send(String body, String signature) throws Exception {
        return mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON)
                .header("X-Signature", signature).content(body.getBytes(StandardCharsets.UTF_8)));
    }

    private ResultActions move(PlacedOrder order, String actor, String status) throws Exception {
        return mvc.perform(post("/api/orders/" + order.id() + "/status").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Bearer " + order.actor(actor)).content("{\"status\":\"" + status + "\"}"));
    }

    private static String sign(String body, Instant at) throws Exception {
        return sign(body, at, SECRET);
    }

    /** Written from the brief's formula, separately from the production signer. */
    private static String sign(String body, Instant at, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String t = String.valueOf(at.getEpochSecond());
        return "t=" + t + ",v1=" + HexFormat.of().formatHex(mac.doFinal((t + "." + body).getBytes(StandardCharsets.UTF_8)));
    }

    private static String event(String id, String type, String orderId, BigDecimal amount) {
        return "{\"id\":\"%s\",\"type\":\"%s\",\"data\":{\"order_id\":\"%s\",\"amount\":%s}}"
                .formatted(id, type, orderId, amount);
    }

    private static String id() {
        return "evt-" + UUID.randomUUID();
    }

    private String payment(PlacedOrder order) {
        return jdbc.queryForObject("select status from payments where order_id = ?::uuid", String.class, order.id());
    }

    private List<String> events(PlacedOrder order) {
        return jdbc.queryForList("select event_type from outbox_events where aggregate_id = ?::uuid order by created_at",
                String.class, order.id());
    }
}
