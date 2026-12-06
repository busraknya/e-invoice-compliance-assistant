package com.einvoice.assistant.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Our own Gemini client with a timeout.
 * Spring AI has no timeout property for Gemini, and it creates its Client only when
 * no other Client bean exists (@ConditionalOnMissingBean). So this bean replaces it.
 * The Google SDK also has its own hidden retry (default 5 attempts with growing waits);
 * we limit it here. For Gemini this is the only retry layer that really runs.
 */
@Configuration(proxyBeanMethods = false)
@Profile("gemini")
class GeminiClientConfig {

    @Bean
    Client googleGenAiClient(
            @Value("${spring.ai.google.genai.api-key}") String apiKey,
            @Value("${app.ai.timeout:20s}") Duration timeout,
            @Value("${app.ai.max-attempts:2}") int maxAttempts) {
        return Client.builder()
                .apiKey(apiKey)
                .httpOptions(HttpOptions.builder()
                        .timeout(Math.toIntExact(timeout.toMillis())) // whole call, in milliseconds
                        .retryOptions(HttpRetryOptions.builder().attempts(maxAttempts).build())
                        .build())
                .build();
    }
}
