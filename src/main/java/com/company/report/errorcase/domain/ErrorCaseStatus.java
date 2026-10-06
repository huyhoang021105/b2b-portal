package com.company.report.errorcase.domain;

public enum ErrorCaseStatus {
    NEW,
    ACKNOWLEDGED,
    IN_PROGRESS,
    RESOLVED,
    WONT_FIX,
    REOPENED;

    public boolean isClosed() { return this == RESOLVED || this == WONT_FIX; }

    public boolean canTransitionTo(ErrorCaseStatus next) {
        if (next == this) return true;
        if (isClosed() || next == NEW || next == REOPENED) return false;
        return next == IN_PROGRESS || next.isClosed()
                || (next == ACKNOWLEDGED && this != IN_PROGRESS);
    }
}
