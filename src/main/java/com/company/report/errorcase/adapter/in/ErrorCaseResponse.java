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
        Instant lastSeenAt, String tenantPath, String assigneeUserId, String resolutionNote,
        Instant dueAt, Instant resolvedAt, String resolvedBy
) {
    public ErrorCaseResponse(String id, String fingerprint, String source, String component, String errorCode,
            String severity, String status, long occurrenceCount, Instant firstSeenAt, Instant lastSeenAt) {
        this(id, fingerprint, source, component, errorCode, severity, status, occurrenceCount, firstSeenAt,
                lastSeenAt, null, null, null, null, null, null);
    }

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
                errorCase.getLastSeenAt(), errorCase.getTenantPath(), errorCase.getAssigneeUserId(),
                errorCase.getResolutionNote(), errorCase.getDueAt(), errorCase.getResolvedAt(), errorCase.getResolvedBy()
        );
    }
}
