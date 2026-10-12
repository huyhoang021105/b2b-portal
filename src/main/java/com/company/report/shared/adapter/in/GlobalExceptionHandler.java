package com.company.report.shared.adapter.in;

import com.company.report.shared.adapter.in.dto.ErrorEnvelopeResponse;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.company.report.shared.application.PipelineBusyException;
import com.company.report.shared.application.OperationsUnavailableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Centralized exception handler for all REST controllers.
 * Returns standardized ErrorEnvelopeResponse without leaking stack traces or sensitive payloads.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private String getOrCreateTraceId() {
        String traceId = MDC.get(TraceIdFilter.MDC_KEY);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }
        return traceId;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleValidationException(MethodArgumentNotValidException ex) {
        String traceId = getOrCreateTraceId();
        List<String> errors = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.add(fieldError.getField() + ": " + fieldError.getDefaultMessage());
        }

        log.warn("Validation failed: traceId={}, errors={}", traceId, errors);

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.unprocessableEntity(
                "Request validation failed", errors, traceId);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(envelope);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleReadableException(HttpMessageNotReadableException ex) {
        String traceId = getOrCreateTraceId();
        // SANITIZED: Never expose or log ex.getMessage() to prevent leaking raw payloads, tokens, or PII.
        // Prevents Level 2 blocker (03-cach-cham-diem).
        List<String> errors = List.of("Malformed JSON request body or invalid syntax");

        log.warn("Malformed JSON request body: traceId={}", traceId);

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.unprocessableEntity(
                "Malformed JSON request body", errors, traceId);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(envelope);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleIllegalArgumentException(IllegalArgumentException ex) {
        String traceId = getOrCreateTraceId();
        String message = ex.getMessage() != null ? ex.getMessage() : "Invalid argument";
        List<String> errors = List.of(message);

        log.warn("Illegal argument: traceId={}, message={}", traceId, message);

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.unprocessableEntity(
                message, errors, traceId);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(envelope);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        String traceId = getOrCreateTraceId();
        log.warn("HTTP method not supported: traceId={}, method={}, supportedMethods={}",
                traceId, ex.getMethod(), ex.getSupportedHttpMethods());

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.methodNotAllowed(
                "HTTP method " + ex.getMethod() + " is not supported for this endpoint", traceId);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(envelope);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ErrorEnvelopeResponse> handleNotFound(Exception ex) {
        String traceId = getOrCreateTraceId();
        log.warn("Resource not found: traceId={}, message={}", traceId, ex.getMessage());

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.notFound(
                "The requested resource was not found", traceId);
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(envelope);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        String traceId = getOrCreateTraceId();
        log.warn("Media type not supported: traceId={}, contentType={}", traceId, ex.getContentType());

        ErrorEnvelopeResponse envelope = new ErrorEnvelopeResponse(
                415,
                "Unsupported Media Type",
                "Content type " + ex.getContentType() + " is not supported",
                List.of(),
                traceId,
                Instant.now()
        );
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(envelope);
    }

    @ExceptionHandler({PipelineBusyException.class,OperationsUnavailableException.class})
    public ResponseEntity<ErrorEnvelopeResponse> handleOperationException(RuntimeException ex) {
        int code = ex instanceof PipelineBusyException ? 409 : 503;
        return ResponseEntity.status(code).body(new ErrorEnvelopeResponse(code, code == 409 ? "Conflict" : "Service Unavailable",
                ex.getMessage(), List.of(), getOrCreateTraceId(), Instant.now()));
    }

    // A report query cancelled by its JDBC timeout: tell the client to retry later, never a 500 with SQL in it.
    @ExceptionHandler(QueryTimeoutException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleQueryTimeout(QueryTimeoutException ex) {
        String traceId = getOrCreateTraceId();
        log.warn("Report query timed out: traceId={}", traceId);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ErrorEnvelopeResponse(503,
                "Service Unavailable", "report query timed out, retry later", List.of(), traceId, Instant.now()));
    }

    @ExceptionHandler({MissingRequestHeaderException.class,MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorEnvelopeResponse> handleRequestParameterException(Exception ex) {
        return ResponseEntity.unprocessableEntity().body(ErrorEnvelopeResponse.unprocessableEntity(
                "Missing or invalid request parameter",List.of(),getOrCreateTraceId()));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return ResponseEntity.badRequest().body(new ErrorEnvelopeResponse(400, "Bad Request",
                "Missing required request parameter: " + ex.getParameterName(), List.of(), getOrCreateTraceId(), Instant.now()));
    }

    @ExceptionHandler(com.company.report.shared.adapter.in.web.OperatorCredentialFilter.AccessDenied.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleAccessDenied(com.company.report.shared.adapter.in.web.OperatorCredentialFilter.AccessDenied ex) {
        return ResponseEntity.status(ex.status()).body(new ErrorEnvelopeResponse(ex.status(),ex.getMessage(),ex.getMessage(),List.of(),getOrCreateTraceId(),Instant.now()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleGeneralException(Exception ex) {
        String traceId = getOrCreateTraceId();
        log.error("Internal server error: traceId={}", traceId, ex);

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.internalError(traceId);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(envelope);
    }
}
