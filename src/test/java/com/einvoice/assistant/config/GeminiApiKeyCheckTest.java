package com.einvoice.assistant.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class GeminiApiKeyCheckTest {

    @Test
    void missingKey_stopsStartup() {
        assertThrows(IllegalStateException.class, () -> new GeminiApiKeyCheck(""));
        assertThrows(IllegalStateException.class, () -> new GeminiApiKeyCheck("   "));
    }

    @Test
    void presentKey_isAccepted() {
        assertDoesNotThrow(() -> new GeminiApiKeyCheck("test-key-not-real"));
    }
}
