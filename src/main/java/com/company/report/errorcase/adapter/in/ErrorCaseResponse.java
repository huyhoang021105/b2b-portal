package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.domain.ErrorCase;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.Instant;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ErrorCaseResponse(
        String id,
        String fingerprint,
        String source,
        String component,
        String errorCode,
        String severity,
        String status,
        long occurrenceCount,
        Instant firstSeenAt,
        Instant lastSeenAt
) {
    public static ErrorCaseResponse fromDomain(ErrorCase errorCase) {
        return new ErrorCaseResponse(
                errorCase.getId(),
                errorCase.getFingerprint(),
                errorCase.getSource(),
                errorCase.getComponent(),
                errorCase.getErrorCode(),
                errorCase.getSeverity().name(),
                errorCase.getStatus().name(),
                errorCase.getOccurrenceCount(),
                errorCase.getFirstSeenAt(),
                errorCase.getLastSeenAt()
        );
    }
}
