package com.tomatolive.payment;

import com.tomatolive.payment.PaymentDtos.WebhookEvent;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** Plays the outside payment company: it reports results only through the signed public webhook. */
@Component
@ConditionalOnProperty(name = "tomato.payment.mock-enabled", havingValue = "true")
class MockPaymentProvider {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final PaymentProperties properties;
    private final WebhookSignature signature;
    private final JsonMapper json;
    private final RestClient http;

    MockPaymentProvider(PaymentProperties properties, WebhookSignature signature, JsonMapper json) {
        this.properties = properties;
        this.signature = signature;
        this.json = json;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(TIMEOUT);
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    void report(UUID orderId, BigDecimal amount, boolean succeeded) {
        byte[] body = json.writeValueAsBytes(new WebhookEvent("mock-" + UUID.randomUUID(),
                succeeded ? PaymentDtos.SUCCEEDED : PaymentDtos.FAILED,
                new WebhookEvent.Data(orderId.toString(), amount)));
        http.post().uri(properties.mockWebhookUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .header(WebhookSignature.HEADER, signature.sign(body))
                .body(body)
                .retrieve().toBodilessEntity();
    }
}
