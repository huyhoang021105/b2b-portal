package com.company.report.ingest.adapter.in;

import com.company.report.ingest.adapter.in.dto.ErrorEnvelopeResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TRACE_ID_KEY = "traceId";

    private String getOrCreateTraceId() {
        String traceId = MDC.get(TRACE_ID_KEY);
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

        log.warn("{\"traceId\": \"{}\", \"error\": \"Validation failed\", \"details\": \"{}\"}",
                traceId, errors);

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.unprocessableEntity(
                "Request validation failed", errors, traceId);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(envelope);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleReadableException(HttpMessageNotReadableException ex) {
        String traceId = getOrCreateTraceId();
        List<String> errors = List.of(ex.getMessage() != null ? ex.getMessage() : "Malformed JSON request");

        log.warn("{\"traceId\": \"{}\", \"error\": \"Malformed JSON payload\", \"details\": \"{}\"}",
                traceId, ex.getMessage());

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.unprocessableEntity(
                "Malformed JSON request body", errors, traceId);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(envelope);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleIllegalArgumentException(IllegalArgumentException ex) {
        String traceId = getOrCreateTraceId();
        List<String> errors = List.of(ex.getMessage());

        log.warn("{\"traceId\": \"{}\", \"error\": \"Illegal argument\", \"details\": \"{}\"}",
                traceId, ex.getMessage());

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.unprocessableEntity(
                ex.getMessage(), errors, traceId);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(envelope);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorEnvelopeResponse> handleGeneralException(Exception ex) {
        String traceId = getOrCreateTraceId();
        log.error("{\"traceId\": \"{}\", \"error\": \"Internal server error\", \"exception\": \"{}\"}",
                traceId, ex.getMessage(), ex);

        ErrorEnvelopeResponse envelope = ErrorEnvelopeResponse.internalError(traceId);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(envelope);
    }
}
