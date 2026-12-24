package com.tomatolive.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import com.tomatolive.user.Role;
import com.tomatolive.user.UserService;
import java.time.Clock;
import java.time.Duration;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.ResultActions;

@ExtendWith(OutputCaptureExtension.class)
class AuthTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtEncoder encoder;
    @Autowired
    private UserService users;

    @Test
    void registersAndLogsInIgnoringEmailCase() throws Exception {
        String email = email();
        register(email, "CUSTOMER", "").andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        String body = login(email.toUpperCase(), "password-1").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        callWith(JsonPath.read(body, "$.token")).andExpect(status().isNotFound());
        String hash = jdbc.queryForObject("select password_hash from users where email = ?", String.class, email);
        assertThat(hash).startsWith("$2").doesNotContain("password-1");
    }

    @Test
    void wrongPasswordAndUnknownEmailLookTheSame() throws Exception {
        String email = email();
        register(email, "CUSTOMER", "");
        for (ResultActions result : new ResultActions[] {
                login(email, "wrong-password"), login(email(), "password-1")}) {
            result.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
                    .andExpect(jsonPath("$.error.message").value("Invalid email or password"));
        }
    }

    @Test
    void nullCharacterInLoginIsBadRequest() throws Exception {
        login("a\\u0000b", "password-1").andExpect(status().isBadRequest());
    }

    @Test
    void disabledAccountCannotLogIn() throws Exception {
        String email = email();
        register(email, "CUSTOMER", "");
        jdbc.update("update users set status = 'DISABLED' where email = ?", email);
        login(email, "password-1").andExpect(status().isUnauthorized());
    }

    @Test
    void adminCannotBeRegisteredButIsCreatedFromConfiguration() throws Exception {
        register(email(), "ADMIN", "").andExpect(status().isForbidden());
        login("admin@example.com", "admin-password").andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void restaurantNeedsALocationAndFailedRegistrationLeavesNoAccount() throws Exception {
        String email = email();
        register(email, "RESTAURANT", "").andExpect(status().isBadRequest());
        assertThat(users.emailExists(email)).isFalse();
        register(email, "RESTAURANT", ",\"location\":{\"lat\":28.6,\"lng\":77.2}").andExpect(status().isCreated());
    }

    @Test
    void riderGetsDefaultCapacityAndCannotChooseIt() throws Exception {
        String email = email();
        register(email, "RIDER", ",\"capacity\":99").andExpect(status().isCreated());
        assertThat(jdbc.queryForObject(
                "select r.capacity from riders r join users u using (id) where u.email = ?", Integer.class, email))
                .isEqualTo(2);
    }

    @Test
    void parallelRegistrationsOfOneEmailCreateOneAccount(CapturedOutput output) throws Exception {
        String email = email();
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            var results = IntStream.range(0, threads).<Future<Integer>>mapToObj(i -> pool.submit(() -> {
                start.await();
                return register(email, "CUSTOMER", "").andReturn().getResponse().getStatus();
            })).toList();
            start.countDown();
            var statuses = new java.util.ArrayList<Integer>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(Collections.frequency(statuses, 201)).isEqualTo(1);
            assertThat(Collections.frequency(statuses, 409)).isEqualTo(threads - 1);
            // The driver would otherwise put every value of the refused row into its error message.
            assertThat(output).contains("users_email_unique").doesNotContain(email, "$2a$");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"email\":\"not-an-email\",\"password\":\"password-1\",\"name\":\"A\",\"role\":\"CUSTOMER\"}",
            "{\"email\":\"a@example.com\",\"password\":\"short\",\"name\":\"A\",\"role\":\"CUSTOMER\"}",
            "{\"email\":\"a@example.com\",\"password\":\"password-1\",\"name\":\" \",\"role\":\"CUSTOMER\"}",
            "{\"email\":\"a@example.com\",\"password\":\"password-1\",\"name\":\"A\",\"role\":\"CHEF\"}",
            "{\"email\":\"a@example.com\",\"password\":\"password-1\",\"name\":\"A\",\"role\":\"RESTAURANT\","
                    + "\"location\":{\"lat\":91,\"lng\":0}}",
            "{\"email\":\"a@example.com\",\"password\":\"€€€€€€€€€€€€€€€€€€€€€€€€€€€€€€\",\"name\":\"A\",\"role\":\"CUSTOMER\"}",
            "{\"email\":\"a@example.com\",\"password\":\"password-1\",\"name\":\"a\\u0000b\",\"role\":\"CUSTOMER\"}",
            "{not json"})
    void invalidRegistrationIsRefused(String body) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.correlation_id").isNotEmpty());
    }

    @Test
    void missingTamperedAndForgedTokensAreRefused() throws Exception {
        String token = JsonPath.read(register(email(), "CUSTOMER", "").andReturn().getResponse()
                .getContentAsString(), "$.token");
        String[] parts = token.split("\\.");
        String adminClaims = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                new String(java.util.Base64.getUrlDecoder().decode(parts[1])).replace("CUSTOMER", "ADMIN").getBytes());
        String noneHeader = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes());

        mvc.perform(get("/api/restaurants/" + UUID.randomUUID() + "/menu"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.correlation_id").isNotEmpty());
        callWith(parts[0] + "." + adminClaims + "." + parts[2]).andExpect(status().isUnauthorized());
        callWith(noneHeader + "." + parts[1] + ".").andExpect(status().isUnauthorized());
        callWith("garbage").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void expiredTokenIsRefused() throws Exception {
        var user = users.create(email(), "x", "A", Role.CUSTOMER);
        var properties = new JwtProperties("x".repeat(32), Duration.ofHours(1));
        Clock now = Clock.systemUTC();
        String valid = new TokenService(encoder, properties, Clock.offset(now, Duration.ofMinutes(-59))).issue(user);
        String expired = new TokenService(encoder, properties, Clock.offset(now, Duration.ofMinutes(-61))).issue(user);

        callWith(valid).andExpect(status().isNotFound());
        callWith(expired).andExpect(status().isUnauthorized());
    }

    /** Asks for an unknown restaurant's menu: 404 means the token was accepted. */
    private ResultActions callWith(String token) throws Exception {
        return mvc.perform(get("/api/restaurants/" + UUID.randomUUID() + "/menu")
                .header("Authorization", "Bearer " + token));
    }

    private ResultActions register(String email, String role, String extraJson) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"password-1","name":"Test","role":"%s"%s}"""
                .formatted(email, role, extraJson)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s"}""".formatted(email, password)));
    }

    private static String email() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }
}
