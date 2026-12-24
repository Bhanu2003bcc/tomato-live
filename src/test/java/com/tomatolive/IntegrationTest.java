package com.tomatolive;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Base for tests that run the whole application against a real PostgreSQL and Redis shared by the test run. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        Startables.deepStart(POSTGRES, REDIS).join();
    }

    @Autowired
    protected MockMvc mvc;

    /** A placed, unpaid order and the actors JSON it was made with. */
    protected record PlacedOrder(String id, java.math.BigDecimal total, String actors) {

        public String actor(String path) {
            return JsonPath.read(actors, "$." + path);
        }
    }

    protected PlacedOrder placeOrder() throws Exception {
        String actors = createActors(1, 1, 2);
        String customer = "Bearer " + JsonPath.read(actors, "$.customers[0].token");
        String restaurant = JsonPath.read(actors, "$.restaurants[0].id");
        String item = JsonPath.read(mvc.perform(get("/api/restaurants/" + restaurant + "/menu")
                .header("Authorization", customer)).andReturn().getResponse().getContentAsString(), "$.items[0].id");
        String order = mvc.perform(post("/api/orders").header("Authorization", customer)
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"restaurant_id":"%s","items":[{"menu_item_id":"%s","quantity":2}],"delivery_location":{"lat":28.62,"lng":77.21}}"""
                .formatted(restaurant, item))).andReturn().getResponse().getContentAsString();
        Number total = JsonPath.read(order, "$.total");
        return new PlacedOrder(JsonPath.read(order, "$.id"), new java.math.BigDecimal(total.toString()), actors);
    }

    /** JSON from the evaluation hook, holding actor IDs and tokens. */
    protected String createActors(int riders, int restaurants, int customers) throws Exception {
        return mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content("""
                {"riders":%d,"restaurants":%d,"customers":%d,"near":{"lat":28.6139,"lng":77.2090},"rider_capacity":2}"""
                .formatted(riders, restaurants, customers))).andReturn().getResponse().getContentAsString();
    }
}
