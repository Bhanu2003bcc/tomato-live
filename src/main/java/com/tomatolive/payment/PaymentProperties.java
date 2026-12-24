package com.tomatolive.payment;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tomato.payment")
record PaymentProperties(String webhookSecret, Duration timestampTolerance, URI mockWebhookUrl) {

    PaymentProperties {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new IllegalArgumentException("WEBHOOK_SECRET must be set");
        }
    }

    /** The default toString would print the secret. */
    @Override
    public String toString() {
        return "PaymentProperties[timestampTolerance=" + timestampTolerance + "]";
    }
}
