package com.einvoice.assistant.document;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How chunks are sent to the embedding model: in groups of {@code batchSize},
 * with {@code pause} between two groups (free Gemini quota, stage 2 finding: 429).
 * Values come from app.ingestion.* in application.yml.
 */
@ConfigurationProperties(prefix = "app.ingestion")
public record IngestionProperties(int batchSize, Duration pause) {

    public IngestionProperties {
        // Fail at startup with a clear message, not later in the middle of an upload.
        if (batchSize < 1) {
            throw new IllegalArgumentException("app.ingestion.batch-size must be at least 1");
        }
        if (pause == null || pause.isNegative()) {
            throw new IllegalArgumentException("app.ingestion.pause must be zero or positive");
        }
    }
}
