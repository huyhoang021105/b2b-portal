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
    private final String tenantPath;
    private final String assigneeUserId;
    private final String resolutionNote;
    private final Instant dueAt;
    private final Instant resolvedAt;
    private final String resolvedBy;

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
        this(id, fingerprint, source, component, errorCode, severity, status, occurrenceCount,
                firstSeenAt, lastSeenAt, null, null, null, null, null, null);
    }

    public ErrorCase(String id, String fingerprint, String source, String component, String errorCode,
                     ErrorSeverity severity, ErrorCaseStatus status, long occurrenceCount,
                     Instant firstSeenAt, Instant lastSeenAt, String tenantPath, String assigneeUserId,
                     String resolutionNote, Instant dueAt, Instant resolvedAt, String resolvedBy) {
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
        this.tenantPath = tenantPath;
        this.assigneeUserId = assigneeUserId;
        this.resolutionNote = resolutionNote;
        this.dueAt = dueAt;
        this.resolvedAt = resolvedAt;
        this.resolvedBy = resolvedBy;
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
        return withOccurrence(occurredAt, severity);
    }

    public ErrorCase withOccurrence(Instant occurredAt, ErrorSeverity incomingSeverity) {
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
                incomingSeverity != null && incomingSeverity.ordinal() < severity.ordinal() ? incomingSeverity : severity,
                newStatus,
                this.occurrenceCount + 1,
                newFirstSeenAt,
                newLastSeenAt, tenantPath, assigneeUserId, resolutionNote, dueAt,
                status.isClosed() ? null : resolvedAt, status.isClosed() ? null : resolvedBy
        );
    }
    public String getTenantPath() { return tenantPath; }
    public String getAssigneeUserId() { return assigneeUserId; }
    public String getResolutionNote() { return resolutionNote; }
    public Instant getDueAt() { return dueAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public String getResolvedBy() { return resolvedBy; }

    public ErrorCase withSla(String tenant, Instant deadline) {
        return new ErrorCase(id, fingerprint, source, component, errorCode, severity, status,
                occurrenceCount, firstSeenAt, lastSeenAt, tenant, assigneeUserId, resolutionNote,
                deadline, resolvedAt, resolvedBy);
    }

    public ErrorCase apply(ErrorCaseChange change, Instant now) {
        if (!status.canTransitionTo(change.status())) throw new CaseConflictException("invalid error case transition");
        return new ErrorCase(id, fingerprint, source, component, errorCode, severity, change.status(),
                occurrenceCount, firstSeenAt, lastSeenAt, tenantPath,
                change.assigneeSpecified() ? change.assignee() : assigneeUserId,
                change.noteSpecified() ? change.note() : resolutionNote, dueAt,
                change.status().isClosed() ? (status.isClosed() ? resolvedAt : now) : null,
                change.status().isClosed() ? (status.isClosed() ? resolvedBy : change.actor()) : null);
    }

}
