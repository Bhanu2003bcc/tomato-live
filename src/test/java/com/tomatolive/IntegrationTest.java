package com.tomatolive;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Base for tests that run the whole application against a real PostgreSQL shared by the test run. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mvc;

    /** JSON from the evaluation hook, holding actor IDs and tokens. */
    protected String createActors(int riders, int restaurants, int customers) throws Exception {
        return mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content("""
                {"riders":%d,"restaurants":%d,"customers":%d,"near":{"lat":28.6139,"lng":77.2090},"rider_capacity":2}"""
                .formatted(riders, restaurants, customers))).andReturn().getResponse().getContentAsString();
    }
}
