package com.tomatolive.dispatch;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param radiusMeters  how far from the restaurant a rider may be
 * @param offerTtl      how long a rider has to accept
 * @param retryMax      longest wait between attempts when no rider is available
 * @param offerCooldown how long before the same rider may be offered the same order again
 */
@ConfigurationProperties("tomato.dispatch")
record DispatchProperties(double radiusMeters, Duration offerTtl, Duration retryMax, Duration offerCooldown) {
}
