package com.tomatolive.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tomato.jwt")
record JwtProperties(String secret, Duration ttl) {

    private static final int MIN_SECRET_BYTES = 32;

    JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        if (ttl == null || !ttl.isPositive()) {
            throw new IllegalArgumentException("JWT_TTL must be positive");
        }
    }

    /** The default toString would print the secret. */
    @Override
    public String toString() {
        return "JwtProperties[ttl=" + ttl + "]";
    }
}
