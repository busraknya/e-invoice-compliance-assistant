package com.einvoice.assistant.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Retrieval settings (app.rag.* in application.yml).
 * topK: how many chunks go into the prompt. similarityThreshold: chunks with a lower
 * cosine score are dropped; if none is left, the model is not called at all.
 */
@ConfigurationProperties(prefix = "app.rag")
public record RagProperties(int topK, double similarityThreshold) {

    public RagProperties {
        if (topK < 1 || topK > 20) {
            throw new IllegalArgumentException("app.rag.top-k must be between 1 and 20");
        }
        if (similarityThreshold < 0 || similarityThreshold > 1) {
            throw new IllegalArgumentException("app.rag.similarity-threshold must be between 0 and 1");
        }
    }
}
