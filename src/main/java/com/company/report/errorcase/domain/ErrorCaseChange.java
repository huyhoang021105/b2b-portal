package com.company.report.errorcase.domain;

import java.util.Objects;
import java.util.UUID;

public record ErrorCaseChange(ErrorCaseStatus status, boolean assigneeSpecified, String assignee,
        boolean noteSpecified, String note, UUID requestId, String actor, String traceId) {
    public ErrorCaseChange {
        Objects.requireNonNull(status); Objects.requireNonNull(requestId);
        if (actor == null || actor.isBlank()) throw new IllegalArgumentException("authenticated actor is required");
        if (assignee != null && (assignee.isBlank() || assignee.length() > 100)) throw new IllegalArgumentException("invalid assignee");
        if (note != null && note.length() > 4000) throw new IllegalArgumentException("resolution note is too long");
    }
}
