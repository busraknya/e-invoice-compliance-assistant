package com.einvoice.assistant.common;

import com.einvoice.assistant.document.DuplicateDocumentException;
import com.einvoice.assistant.document.InvalidDocumentException;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into one safe format (ProblemDetail, RFC 9457).
 * The parent class already handles standard Spring MVC errors (bad JSON, 404, 405 ...).
 * Internal details go to the log only, never to the client.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 400: @Valid failed. Field name + rule message only; never the rejected value (it may hold personal data). */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Request validation failed.");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /**
     * 400: an upload broke a rule (wrong type, bad language, bad name ...).
     * The message is safe to show: InvalidDocumentException only carries fixed texts, never user input.
     * Oversized uploads (413) are already handled by the parent class.
     */
    @ExceptionHandler(InvalidDocumentException.class)
    public ProblemDetail handleInvalidDocument(InvalidDocumentException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** 409: the same file is already stored. The client gets the existing id, so it can use that one. */
    @ExceptionHandler(DuplicateDocumentException.class)
    public ProblemDetail handleDuplicateDocument(DuplicateDocumentException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        if (ex.existingId() != null) {
            problem.setProperty("documentId", ex.existingId());
        }
        return problem;
    }

    /** 503 for model failures, 500 for everything else. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleOther(Exception ex) {
        if (isModelError(ex)) {
            log.warn("AI model call failed (chat or embedding): {}", rootCause(ex).toString());
            return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                    "The AI model is not available right now. Please try again later.");
        }
        log.error("Unexpected error", ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong.");
    }

    /**
     * Gemini wraps its errors in a plain RuntimeException, so we look at the cause chain.
     * ApiException = Gemini HTTP error (4xx/5xx); GenAiIOException = Gemini network error or timeout;
     * Transient/NonTransientAiException and ResourceAccessException = Ollama (HTTP client).
     */
    private static boolean isModelError(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof ApiException
                    || t instanceof GenAiIOException
                    || t instanceof TransientAiException
                    || t instanceof NonTransientAiException
                    || t instanceof ResourceAccessException) {
                return true;
            }
        }
        return false;
    }

    private static Throwable rootCause(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t;
    }
}
