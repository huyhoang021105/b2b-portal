package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.domain.*;
import com.company.report.shared.adapter.in.dto.ErrorEnvelopeResponse;
import com.company.report.shared.adapter.in.web.TraceIdFilter;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.*;

@RestControllerAdvice
@Order(-1)
public class ErrorCaseExceptionHandler {
    @ExceptionHandler({CaseConflictException.class,CaseNotFoundException.class})
    public ResponseEntity<ErrorEnvelopeResponse> handle(RuntimeException ex) {
        int code = ex instanceof CaseNotFoundException ? 404 : 409;
        return ResponseEntity.status(code).body(new ErrorEnvelopeResponse(code,code == 404 ? "Not Found" : "Conflict",
                ex.getMessage(),List.of(),Optional.ofNullable(MDC.get(TraceIdFilter.MDC_KEY)).orElseGet(() -> UUID.randomUUID().toString()),Instant.now()));
    }
}
