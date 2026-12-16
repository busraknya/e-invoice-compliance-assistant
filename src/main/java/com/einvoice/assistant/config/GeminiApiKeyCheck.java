package com.einvoice.assistant.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fail fast: stop the app at startup when the Gemini API key is missing,
 * instead of failing later on the first user request.
 * Needed in every profile: embeddings always use Gemini.
 * The key value itself is never logged or printed.
 */
@Component
class GeminiApiKeyCheck {

    GeminiApiKeyCheck(@Value("${GEMINI_API_KEY:}") String apiKey) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException(
                    "GEMINI_API_KEY is missing. Copy .env.example to .env and set your key.");
        }
    }
}
