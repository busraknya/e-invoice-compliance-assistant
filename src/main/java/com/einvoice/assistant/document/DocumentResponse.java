package com.einvoice.assistant.document;

import java.util.UUID;

/** What the client gets back after a successful upload. */
public record DocumentResponse(UUID id, String filename, String language, int chunkCount) {}
