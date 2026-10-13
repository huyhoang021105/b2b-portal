package com.company.report.access.adapter.in;

import com.company.report.access.domain.PermissionDeniedException;
import com.company.report.access.domain.ScopeAccessDeniedException;
import com.company.report.shared.adapter.in.dto.ErrorEnvelopeResponse;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 403 for a scope outside the caller's grants, or a missing write permission on the target scope.
 * Kept here, not in the shared handler, so shared does not depend on access.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AccessExceptionHandler {

    @ExceptionHandler(ScopeAccessDeniedException.class)
    public ResponseEntity<ErrorEnvelopeResponse> denied(ScopeAccessDeniedException ex) {
        return forbidden(ex.getMessage());
    }

    @ExceptionHandler(PermissionDeniedException.class)
    public ResponseEntity<ErrorEnvelopeResponse> missingPermission(PermissionDeniedException ex) {
        return forbidden(ex.getMessage());
    }

    private static ResponseEntity<ErrorEnvelopeResponse> forbidden(String message) {
        String trace = Optional.ofNullable(MDC.get(TraceIdFilter.MDC_KEY)).orElseGet(() -> UUID.randomUUID().toString());
        return ResponseEntity.status(403)
                .body(new ErrorEnvelopeResponse(403, "Forbidden", message, List.of(), trace, Instant.now()));
    }
}
