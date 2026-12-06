package com.einvoice.assistant.chat;

/** API response body for POST /api/chat. */
public record ChatAnswer(String answer, String model, long durationMs) {
}
