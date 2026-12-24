package com.tomatolive.support;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;

/** Sets up Gemini, or nothing when there is no key. */
@Configuration
class SupportConfig {

    private static final Logger log = LoggerFactory.getLogger(SupportConfig.class);
    /** Includes the model's hidden thinking, so it is far more than an answer needs. */
    private static final int MAX_OUTPUT_TOKENS = 2048;

    @Bean
    AiAssistant aiAssistant(SupportProperties properties, Clock clock) {
        boolean enabled = !properties.apiKey().isBlank();
        log.info("Support answers: {}", enabled ? "Gemini model " + properties.model() : "templates only, no AI key set");
        return new AiAssistant(enabled ? gemini(properties, HttpOptions.builder()) : null, properties.apiKey().strip(),
                properties.aiTimeout(), clock);
    }

    /** Nothing is retried: the customer is waiting, and a template answer is ready. */
    static ChatModel gemini(SupportProperties properties, HttpOptions.Builder http) {
        Client client = Client.builder().apiKey(properties.apiKey().strip()).vertexAI(false)
                .httpOptions(http.timeout((int) properties.aiTimeout().toMillis())
                        .retryOptions(HttpRetryOptions.builder().attempts(1)).build())
                .build();
        return GoogleGenAiChatModel.builder().genAiClient(client)
                .options(GoogleGenAiChatOptions.builder().model(properties.model()).temperature(0.0)
                        .maxOutputTokens(MAX_OUTPUT_TOKENS).build())
                .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0)))
                .build();
    }
}
