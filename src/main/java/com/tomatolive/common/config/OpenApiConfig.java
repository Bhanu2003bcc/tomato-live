package com.tomatolive.common.config;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.tomatolive.common.error.ErrorResponse;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import java.util.Map;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String DESCRIPTION = """
            Food ordering, rider dispatch and live tracking.

            **Versions.** Every address starts with `/api/v1`. The same addresses without `/v1`, such as `/api/orders`,
            always mean version 1. A change that would break a caller gets a new version beside this one.

            **Signing in.** Send `Authorization: Bearer <token>`. Tokens come from `POST /api/v1/auth/register`,
            `POST /api/v1/auth/login` or, on an evaluation server, `POST /api/v1/eval/actors`. The roles are customer,
            restaurant, rider and admin; each endpoint says who may use it.

            **One order from start to finish**

            1. `POST /api/v1/eval/actors` creates riders, restaurants and customers with tokens.
            2. `GET /api/v1/restaurants/{id}/menu` gives the item IDs an order needs.
            3. The customer calls `POST /api/v1/orders` and may follow it live with `GET /api/v1/orders/{id}/track`.
            4. The payment provider calls `POST /api/v1/payments/webhook`. Unpaid orders cannot be accepted.
            5. The restaurant sets the status to `ACCEPTED`, then `READY`.
            6. The nearest free rider finds the order in `GET /api/v1/riders/{id}/offers` within a few seconds and has
               30 seconds to accept it. After that, or if they decline, the next rider is asked.
            7. That rider sends `POST /api/v1/riders/{id}/location` every 5 seconds and sets the status to `PICKED_UP`,
               then `DELIVERED`.

            **Errors** always have the same format. `error.code` is stable; `error.message` is for people.""";
    private static final String ERRORS = """
            Any error. 400: invalid request. 401: missing, invalid or expired token or signature. 403: wrong role, or
            someone else's data. 404: not found. 409: not possible in the current state. 422: conflicts with an earlier
            request or with the order. 429: too many requests. 503: a data store is unavailable.""";
    private static final Map<String, Object> ERROR_EXAMPLE = Map.of(
            "error", Map.of("code", "ILLEGAL_TRANSITION", "message", "Order cannot move from PLACED to READY",
                    "details", List.of()),
            "correlation_id", "0b0e7f3c-5d0a-4f0e-9a4e-3f6f4f1f8f1a");

    @Bean
    OpenAPI openApi() {
        return new OpenAPI().info(new Info().title("Tomato Live API").version("v1").description(DESCRIPTION))
                .components(new Components().addSecuritySchemes("bearer", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }

    /** Every endpoint uses one error format, so it is added to all of them here instead of on each method. */
    @Bean
    GlobalOpenApiCustomizer errorResponses(SpringDocConfigProperties properties) {
        return api -> {
            ResolvedSchema error = ModelConverters.getInstance(properties.isOpenapi31())
                    .resolveAsResolvedSchema(new AnnotatedType(ErrorResponse.class).resolveAsRef(true));
            error.referencedSchemas.forEach(api.getComponents()::addSchemas);
            ApiResponse response = new ApiResponse().description(ERRORS).content(new Content().addMediaType(
                    org.springframework.http.MediaType.APPLICATION_JSON_VALUE,
                    new MediaType().schema(error.schema).example(ERROR_EXAMPLE)));
            api.getPaths().values().forEach(path -> path.readOperations()
                    .forEach(operation -> operation.getResponses().setDefault(response)));
        };
    }

    /** Springdoc does not read spring.jackson settings, so the naming rule is repeated for the docs. */
    @Bean
    ModelResolver modelResolver(ObjectMapperProvider mappers) {
        return new ModelResolver(mappers.jsonMapper().copy()
                .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE));
    }
}
