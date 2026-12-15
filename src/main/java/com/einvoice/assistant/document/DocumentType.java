package com.einvoice.assistant.document;

/**
 * Supported upload types. The media type is decided by us from the checked content,
 * never copied from the client's Content-Type header (the client can send anything).
 */
public enum DocumentType {
    PDF("application/pdf"),
    MARKDOWN("text/markdown");

    private final String mediaType;

    DocumentType(String mediaType) {
        this.mediaType = mediaType;
    }

    public String mediaType() {
        return mediaType;
    }
}
