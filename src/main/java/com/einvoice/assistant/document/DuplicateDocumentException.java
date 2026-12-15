package com.einvoice.assistant.document;

import java.util.UUID;

/** The same file (same SHA-256) was already uploaded. Mapped to 409 Conflict. */
public class DuplicateDocumentException extends RuntimeException {

    private final UUID existingId;

    public DuplicateDocumentException(UUID existingId) {
        super("This document was already uploaded.");
        this.existingId = existingId;
    }

    /** Id of the document that is already stored; may be null if it was deleted in the meantime. */
    public UUID existingId() {
        return existingId;
    }
}
