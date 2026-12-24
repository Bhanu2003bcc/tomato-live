package com.tomatolive.eval;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tomatolive.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class EvalActorsTest extends IntegrationTest {

    /** The request from the brief, unchanged. */
    static final String BRIEF_REQUEST = """
            {
              "riders": 10,
              "restaurants": 5,
              "customers": 20,
              "near": { "lat": 28.6139, "lng": 77.2090 },
              "rider_capacity": 2
            }""";

    @Test
    void returnsTheExactContractShape() throws Exception {
        actors(BRIEF_REQUEST).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$.riders.length()").value(10))
                .andExpect(jsonPath("$.restaurants.length()").value(5))
                .andExpect(jsonPath("$.customers.length()").value(20))
                .andExpect(jsonPath("$.riders[0].length()").value(3))
                .andExpect(jsonPath("$.riders[0].id").isString())
                .andExpect(jsonPath("$.riders[0].token").isString())
                .andExpect(jsonPath("$.riders[0].capacity").value(2))
                .andExpect(jsonPath("$.restaurants[0].length()").value(2))
                .andExpect(jsonPath("$.customers[0].length()").value(2));
    }

    @Test
    void tokensWorkOnlyForTheirOwnRestaurant() throws Exception {
        String body = actors(BRIEF_REQUEST).andReturn().getResponse().getContentAsString();
        String restaurant = JsonPath.read(body, "$.restaurants[0].id");
        String owner = JsonPath.read(body, "$.restaurants[0].token");
        String otherRestaurant = JsonPath.read(body, "$.restaurants[1].token");
        String customer = JsonPath.read(body, "$.customers[0].token");
        String rider = JsonPath.read(body, "$.riders[0].token");

        addItem(restaurant, owner, "120.50").andExpect(status().isCreated())
                .andExpect(jsonPath("$.price").value(120.50));
        for (String token : new String[] {otherRestaurant, customer, rider}) {
            addItem(restaurant, token, "1.00").andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        }
        addItem(restaurant, owner, "0").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details[0].field").value("price"));
        addItem(restaurant, owner, "1.005").andExpect(status().isBadRequest());

        mvc.perform(get("/api/restaurants/" + restaurant + "/menu").header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"riders\":-1,\"restaurants\":0,\"customers\":0,\"near\":{\"lat\":0,\"lng\":0},\"rider_capacity\":1}",
            "{\"riders\":1,\"restaurants\":0,\"customers\":0,\"near\":{\"lat\":0,\"lng\":0},\"rider_capacity\":0}",
            "{\"riders\":1,\"restaurants\":0,\"customers\":0,\"near\":{\"lat\":0,\"lng\":181},\"rider_capacity\":1}",
            "{\"riders\":9999,\"restaurants\":0,\"customers\":0,\"near\":{\"lat\":0,\"lng\":0},\"rider_capacity\":1}"})
    void invalidRequestIsRefused(String body) throws Exception {
        actors(body).andExpect(status().isBadRequest());
    }

    @Test
    void openApiUsesContractFieldNamesAndJwt() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.ActorsRequest.properties", hasKey("rider_capacity")))
                .andExpect(jsonPath("$.components.schemas", not(hasKey("Jwt"))));
    }

    private ResultActions actors(String body) throws Exception {
        return mvc.perform(post("/api/eval/actors").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions addItem(String restaurant, String token, String price) throws Exception {
        return mvc.perform(post("/api/restaurants/" + restaurant + "/menu")
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Dal\",\"price\":" + price + "}"));
    }
}
