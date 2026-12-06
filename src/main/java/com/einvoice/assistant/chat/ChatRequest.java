package com.einvoice.assistant.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** API request body for POST /api/chat. */
public record ChatRequest(
        @NotBlank(message = "question must not be blank")
        @Size(max = 2000, message = "question must be at most 2000 characters")  // short questions about documents; enough for stage 1
        String question
) {
}
