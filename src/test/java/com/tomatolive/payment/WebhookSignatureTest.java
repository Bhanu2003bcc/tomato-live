package com.tomatolive.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tomatolive.common.error.ApiException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class WebhookSignatureTest {

    private static final long NOW = 1_700_000_000L;
    private static final byte[] BODY = "{\"id\":\"evt_1\"}".getBytes(StandardCharsets.UTF_8);
    /** Produced with the openssl command line tool, so it does not depend on our own code. */
    private static final String OPENSSL_HMAC = "c6014fd4b390b4bc9c887a309c78277b7c4c562fbe61a9e713bfc5da054789da";
    private static final String VALID = "t=" + NOW + ",v1=" + OPENSSL_HMAC;

    @Test
    void matchesOpenssl() {
        assertThat(at(NOW).sign(BODY)).isEqualTo(VALID);
        assertThatCode(() -> at(NOW).verify(VALID, BODY)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(longs = {-300, 0, 300})
    void acceptsTimestampsWithinFiveMinutes(long offset) {
        assertThatCode(() -> at(NOW + offset).verify(VALID, BODY)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(longs = {-301, 301, 86_400})
    void refusesOldAndFutureTimestamps(long offset) {
        refused(at(NOW + offset), VALID, BODY);
    }

    @Test
    void refusesAnyChange() {
        refused(at(NOW), VALID, "{\"id\": \"evt_1\"}".getBytes(StandardCharsets.UTF_8));
        refused(at(NOW), VALID, "{\"id\":\"evt_2\"}".getBytes(StandardCharsets.UTF_8));
        refused(at(NOW), VALID, new byte[0]);
        refused(at(NOW), "t=" + (NOW + 1) + ",v1=" + OPENSSL_HMAC, BODY);
        refused(at(NOW), "t=" + NOW + ",v1=" + "0".repeat(64), BODY);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "garbage", "t=,v1=", "t=1700000000", "v1=abc", "t=abc,v1=abc",
            "t=99999999999999999999999,v1=00", "t=1700000000,v1=zz", "t=-1,v1=00"})
    void refusesMalformedHeaders(String header) {
        refused(at(NOW), header, BODY);
    }

    private static void refused(WebhookSignature signature, String header, byte[] body) {
        assertThatThrownBy(() -> signature.verify(header, body)).isInstanceOf(ApiException.class)
                .hasMessage("Invalid webhook signature");
    }

    private static WebhookSignature at(long epochSecond) {
        return new WebhookSignature(
                new PaymentProperties("whsec_vector", Duration.ofMinutes(5), URI.create("http://unused")),
                Clock.fixed(Instant.ofEpochSecond(epochSecond), ZoneOffset.UTC));
    }
}
