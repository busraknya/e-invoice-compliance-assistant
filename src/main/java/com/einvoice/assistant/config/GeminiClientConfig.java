package com.einvoice.assistant.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import java.time.Duration;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One Gemini client with a timeout, shared by chat and embeddings.
 * Spring AI has no timeout property for Gemini, and it creates its own Client and
 * embedding connection only when no such bean exists (@ConditionalOnMissingBean).
 * So the beans below replace them.
 * The Google SDK also has its own hidden retry (default 5 attempts with growing waits);
 * we limit it here. For Gemini this is the only retry layer that really runs.
 * Not limited to the "gemini" profile: embeddings use Gemini in every profile.
 */
@Configuration(proxyBeanMethods = false)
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

    /** Embeddings use the same client, so they get the same timeout and retry limit. */
    @Bean
    GoogleGenAiEmbeddingConnectionDetails googleGenAiEmbeddingConnectionDetails(Client googleGenAiClient) {
        return GoogleGenAiEmbeddingConnectionDetails.builder()
                .genAiClient(googleGenAiClient)
                .build();
    }
}
