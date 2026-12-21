package com.einvoice.assistant.chat;

/**
 * One chunk the answer is based on. {@code number} matches the [n] marker in the answer text.
 * {@code page} is null for Markdown files (they have no pages).
 */
public record Source(int number, String filename, Integer page, double score) {
}
