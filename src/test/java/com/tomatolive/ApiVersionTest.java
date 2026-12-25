package com.tomatolive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Every address starts with /api/v1. The assignment names them without a version, and those must keep working. */
class ApiVersionTest extends IntegrationTest {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void everyAddressWorksWithAndWithoutItsVersion() {
        Map<String, String> versioned = new HashMap<>();
        Map<String, String> plain = new HashMap<>();
        mappings.getHandlerMethods().forEach((mapping, method) -> mapping.getPatternValues().stream()
                .filter(path -> path.startsWith("/api/"))
                .forEach(path -> {
                    String endpoint = mapping.getMethodsCondition() + " " + path.replaceFirst("^/api(/v1)?", "");
                    (path.startsWith("/api/v1/") ? versioned : plain).put(endpoint, method.toString());
                }));
        assertThat(versioned).hasSizeGreaterThan(20).isEqualTo(plain);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/auth/register", "/auth/login", "/payments/webhook", "/eval/actors", "/orders", "/support/ask"})
    void aVersionChangesNothingAboutWhoMayCome(String path) throws Exception {
        MockHttpServletResponse plain = postNothing("/api" + path);
        MockHttpServletResponse versioned = postNothing("/api/v1" + path);
        assertThat(versioned.getStatus()).isEqualTo(plain.getStatus());
        assertThat(error(versioned)).isEqualTo(error(plain));
    }

    @Test
    void bothFormsLeadToTheSameOrder() throws Exception {
        PlacedOrder order = placeOrder();
        mvc.perform(get("/api/v1/orders/" + order.id())
                        .header("Authorization", "Bearer " + order.actor("customers[0].token")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(order.id()));
    }

    @Test
    void aVersionThatDoesNotExistIsNotFound() throws Exception {
        String customer = JsonPath.read(createActors(1, 1, 1), "$.customers[0].token");
        mvc.perform(get("/api/v2/orders").header("Authorization", "Bearer " + customer))
                .andExpect(status().isNotFound());
    }

    private MockHttpServletResponse postNothing(String path) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse();
    }

    private static Object error(MockHttpServletResponse response) throws Exception {
        return JsonPath.read(response.getContentAsString(), "$.error['code', 'message']");
    }
}
