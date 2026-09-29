package com.company.report.errorcase.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Domain entity representing an aggregated error incident.
 * Grouped by fingerprint across occurrences.
 */
public class ErrorCase {

    private final String id;
    private final String fingerprint;
    private final String source;
    private final String component;
    private final String errorCode;
    private final ErrorSeverity severity;
    private final ErrorCaseStatus status;
    private final long occurrenceCount;
    private final Instant firstSeenAt;
    private final Instant lastSeenAt;

    public ErrorCase(String id,
                     String fingerprint,
                     String source,
                     String component,
                     String errorCode,
                     ErrorSeverity severity,
                     ErrorCaseStatus status,
                     long occurrenceCount,
                     Instant firstSeenAt,
                     Instant lastSeenAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.fingerprint = Objects.requireNonNull(fingerprint, "fingerprint must not be null");
        this.source = Objects.requireNonNull(source, "source must not be null");
        this.component = Objects.requireNonNull(component, "component must not be null");
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.severity = Objects.requireNonNull(severity, "severity must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.occurrenceCount = occurrenceCount;
        this.firstSeenAt = Objects.requireNonNull(firstSeenAt, "firstSeenAt must not be null");
        this.lastSeenAt = Objects.requireNonNull(lastSeenAt, "lastSeenAt must not be null");
    }

    public String getId() { return id; }
    public String getFingerprint() { return fingerprint; }
    public String getSource() { return source; }
    public String getComponent() { return component; }
    public String getErrorCode() { return errorCode; }
    public ErrorSeverity getSeverity() { return severity; }
    public ErrorCaseStatus getStatus() { return status; }
    public long getOccurrenceCount() { return occurrenceCount; }
    public Instant getFirstSeenAt() { return firstSeenAt; }
    public Instant getLastSeenAt() { return lastSeenAt; }

    public ErrorCase withOccurrence(Instant occurredAt) {
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        ErrorCaseStatus newStatus = (this.status == ErrorCaseStatus.RESOLVED || this.status == ErrorCaseStatus.WONT_FIX)
                ? ErrorCaseStatus.REOPENED
                : this.status;
        Instant newFirstSeenAt = occurredAt.isBefore(this.firstSeenAt) ? occurredAt : this.firstSeenAt;
        Instant newLastSeenAt = occurredAt.isAfter(this.lastSeenAt) ? occurredAt : this.lastSeenAt;
        return new ErrorCase(
                this.id,
                this.fingerprint,
                this.source,
                this.component,
                this.errorCode,
                this.severity,
                newStatus,
                this.occurrenceCount + 1,
                newFirstSeenAt,
                newLastSeenAt
        );
    }
}
