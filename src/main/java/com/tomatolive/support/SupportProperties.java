package com.tomatolive.support;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param apiKey    Gemini key; when empty, every answer comes from the templates
 * @param aiTimeout longest a customer waits for the AI before getting a template answer
 * @param limits    how long each step may take before an order counts as late
 */
@ConfigurationProperties("tomato.support")
record SupportProperties(String apiKey, String model, Duration aiTimeout, Limits limits) {

    /**
     * @param delivery allowed on top of the estimated travel time
     * @param overall  from payment to delivery
     */
    record Limits(Duration acceptance, Duration preparation, Duration riderSearch, Duration pickup,
            Duration delivery, Duration overall) {
    }
}
