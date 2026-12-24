package com.tomatolive.payment;

import com.tomatolive.common.error.ApiException;
import com.tomatolive.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Signs and checks {@code t=<unix seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")>}. */
@Component
class WebhookSignature {

    static final String HEADER = "X-Signature";
    private static final String ALGORITHM = "HmacSHA256";
    private static final Pattern FORMAT = Pattern.compile("\\s*t=(\\d{1,12})\\s*,\\s*v1=([0-9a-fA-F]{64})\\s*");

    private final PaymentProperties properties;
    private final Clock clock;

    WebhookSignature(PaymentProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    String sign(byte[] rawBody) {
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(hmac(timestamp, rawBody));
    }

    /** All failures give the same answer, so a caller cannot learn which part was wrong. */
    void verify(String header, byte[] rawBody) {
        Matcher matcher = FORMAT.matcher(header == null ? "" : header);
        if (!matcher.matches()) {
            throw invalid();
        }
        String timestamp = matcher.group(1);
        byte[] supplied = HexFormat.of().parseHex(matcher.group(2));
        // MessageDigest.isEqual takes the same time wherever the first difference is.
        boolean authentic = MessageDigest.isEqual(hmac(timestamp, rawBody), supplied);
        Duration age = Duration.ofSeconds(clock.instant().getEpochSecond() - Long.parseLong(timestamp));
        if (!authentic || age.abs().compareTo(properties.timestampTolerance()) > 0) {
            throw invalid();
        }
    }

    private byte[] hmac(String timestamp, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(properties.webhookSecret().getBytes(StandardCharsets.UTF_8), ALGORITHM));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            return mac.doFinal(rawBody);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException invalid() {
        return new ApiException(ErrorCode.UNAUTHENTICATED, "Invalid webhook signature");
    }
}
