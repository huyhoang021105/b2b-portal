package com.company.report.errorcase.domain;

import com.company.report.shared.ScopePath;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ErrorOccurrence(UUID eventId, Instant occurredAt, Instant receivedAt, String tenantPath,
        String source, String component, String errorCode, String resourceType, String resourceId,
        ErrorSeverity severity, String sourceStatus, Integer retryCount, int retryLimit) {
    public ErrorOccurrence {
        Objects.requireNonNull(eventId); Objects.requireNonNull(occurredAt); Objects.requireNonNull(receivedAt);
        ScopePath.parse(tenantPath);
        for (String value : new String[]{source, component, errorCode})
            if (value == null || value.isBlank()) throw new IllegalArgumentException("error source/component/code are required");
        if (retryLimit < 0 || (retryCount != null && retryCount < 0)) throw new IllegalArgumentException("negative retry budget");
        if (severity == null) severity = ErrorSeverity.P2;
    }
    public boolean actionable() {
        return !"OUTBOX_EVENT".equalsIgnoreCase(source)
                || ("FAILED".equalsIgnoreCase(sourceStatus) && retryCount != null && retryCount > retryLimit);
    }
    public String fingerprint() {
        return ErrorCaseDetector.computeFingerprint(tenantPath, source, component, errorCode, resourceType, resourceId);
    }
}
