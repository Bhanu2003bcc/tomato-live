package com.tomatolive;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The documentation is part of the contract: someone who has only /docs must be able to use the API. */
class OpenApiTest extends IntegrationTest {

    private static final List<String> REQUIRED = List.of(
            "post /api/orders", "post /api/orders/{id}/status", "get /api/orders/{id}", "get /api/orders/{id}/track",
            "post /api/riders/{id}/location", "get /api/riders/{id}/offers",
            "post /api/riders/{id}/offers/{offerId}/accept", "post /api/payments/webhook", "post /api/support/ask",
            "post /api/eval/actors");
    private static final List<String> PUBLIC = List.of(
            "post /api/auth/register", "post /api/auth/login", "post /api/payments/webhook", "post /api/eval/actors");

    @Autowired
    private JsonMapper json;
    /** The page shows this version first. */
    private JsonNode api;

    private record Endpoint(String name, JsonNode documentation) {
    }

    @BeforeEach
    void readDocumentation() throws Exception {
        api = read("/v3/api-docs/v1");
    }

    private JsonNode read(String path) throws Exception {
        // A real request, because the server itself interprets the header that a hosting proxy adds.
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("X-Forwarded-Proto", "https").build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    @Test
    void addressUsesHttpsBehindAnHttpsProxy() {
        assertThat(api.at("/servers/0/url").asString()).startsWith("https://localhost");
    }

    @Test
    void everyRequiredEndpointIsListed() {
        assertThat(endpoints().map(Endpoint::name)).containsAll(withVersion(REQUIRED))
                .allMatch(name -> name.contains(" /api/v1/"));
    }

    @Test
    void theAddressesOfTheAssignmentAreListedAsWell() throws Exception {
        List<String> versioned = endpoints().map(Endpoint::name).toList();
        // Someone who only knows the usual address of the description must find them, too.
        api = read("/v3/api-docs");
        assertThat(endpoints().map(Endpoint::name)).containsAll(REQUIRED).containsAll(versioned);
        api = read("/v3/api-docs/unversioned");
        assertThat(withVersion(endpoints().map(Endpoint::name).toList()))
                .containsExactlyInAnyOrderElementsOf(versioned);
        everyEndpointSaysWhatItDoesWhoMayUseItAndHowItFails(PUBLIC);
    }

    @Test
    void theDocumentationPageOpensWithTheVersion() throws Exception {
        JsonNode page = read("/v3/api-docs/swagger-config");
        assertThat(page.path("urls.primaryName").asString()).isEqualTo("v1");
        assertThat(page.path("urls").findValuesAsString("url"))
                .containsExactlyInAnyOrder("/v3/api-docs/v1", "/v3/api-docs/unversioned");
    }

    @Test
    void everyEndpointSaysWhatItDoesWhoMayUseItAndHowItFails() {
        everyEndpointSaysWhatItDoesWhoMayUseItAndHowItFails(withVersion(PUBLIC));
    }

    private void everyEndpointSaysWhatItDoesWhoMayUseItAndHowItFails(List<String> withoutToken) {
        assertThat(endpoints()).allSatisfy(endpoint -> {
            assertThat(endpoint.documentation().path("summary").asString("")).as(endpoint.name()).isNotBlank();
            JsonNode error = endpoint.documentation().at("/responses/default/content/application~1json");
            assertThat(error.at("/schema/$ref").asString("")).as(endpoint.name()).endsWith("/ErrorResponse");
            assertThat(error.at("/example/error/code").asString("")).as(endpoint.name()).isNotBlank();
        });
        assertThat(api.at("/components/schemas/ErrorResponse/properties").propertyNames())
                .containsExactlyInAnyOrder("error", "correlation_id");
        assertThat(api.at("/components/securitySchemes/bearer/bearerFormat").asString()).isEqualTo("JWT");
        assertThat(endpoints().filter(endpoint -> endpoint.documentation().path("security").isArray()
                && endpoint.documentation().path("security").isEmpty()).map(Endpoint::name))
                .containsExactlyInAnyOrderElementsOf(withoutToken);
    }

    @Test
    void everyRequestAndResponseFieldHasAnExample() {
        List<String> without = new ArrayList<>();
        endpoints().forEach(endpoint -> {
            collectWithoutExample(endpoint.name(), endpoint.documentation().path("requestBody"), without);
            endpoint.documentation().path("responses").properties().stream()
                    // The error response has one example as a whole.
                    .filter(response -> !response.getKey().equals("default"))
                    .forEach(response -> collectWithoutExample(
                            endpoint.name() + " " + response.getKey(), response.getValue(), without));
        });
        assertThat(without).isEmpty();
    }

    @Test
    void liveTrackingIsDocumentedAsAnEventStream() {
        JsonNode content = api.at("/paths/~1api~1v1~1orders~1{id}~1track/get/responses/200/content");
        assertThat(content.propertyNames()).containsExactly("text/event-stream");
        assertThat(content.toString()).contains("event:snapshot", "event:location", "event:eta", "event:status");
    }

    private static List<String> withVersion(List<String> endpoints) {
        return endpoints.stream().map(name -> name.replace(" /api/", " /api/v1/")).toList();
    }

    private Stream<Endpoint> endpoints() {
        return api.path("paths").properties().stream().flatMap(path -> path.getValue().properties().stream()
                .map(method -> new Endpoint(method.getKey() + " " + path.getKey(), method.getValue())));
    }

    private void collectWithoutExample(String name, JsonNode body, List<String> without) {
        JsonNode schema = body.at("/content/application~1json/schema");
        if (!schema.isMissingNode()) {
            collectFieldsWithoutExample(name, schema, without);
        }
    }

    /** IDs, times and fixed lists of values need no example: the documentation page fills those in itself. */
    private void collectFieldsWithoutExample(String name, JsonNode schema, List<String> without) {
        if (schema.has("$ref")) {
            collectFieldsWithoutExample(name, api.at(schema.path("$ref").asString().substring(1)), without);
        } else if (schema.has("items")) {
            collectFieldsWithoutExample(name + "[]", schema.path("items"), without);
        } else if (schema.has("properties")) {
            schema.path("properties").properties().forEach(
                    field -> collectFieldsWithoutExample(name + "." + field.getKey(), field.getValue(), without));
        } else if (!schema.has("example") && !schema.has("enum")
                && !List.of("uuid", "date-time").contains(schema.path("format").asString(""))) {
            without.add(name);
        }
    }
}
