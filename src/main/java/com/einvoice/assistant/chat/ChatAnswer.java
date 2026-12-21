package com.einvoice.assistant.chat;

import java.util.List;

/**
 * API response body for POST /api/chat.
 * {@code model} is null when no chunk passed the threshold and the model was not called.
 */
public record ChatAnswer(String answer, String model, long durationMs, List<Source> sources) {
}
