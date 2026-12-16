package com.einvoice.assistant.document;

/**
 * Thrown when an uploaded file breaks an upload rule. Returned to the client as 400.
 * The message goes to the client, so it must be a fixed text: never put the file content
 * or other user input into it.
 */
public class InvalidDocumentException extends RuntimeException {

    public InvalidDocumentException(String message) {
        super(message);
    }
}
