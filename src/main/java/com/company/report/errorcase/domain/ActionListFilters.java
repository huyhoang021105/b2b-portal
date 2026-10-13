package com.company.report.errorcase.domain;

import java.util.Set;

/** Canonical filters shared by the list query and CSV export. */
public record ActionListFilters(Set<ErrorCaseStatus> statuses, ErrorSeverity severity,
                                String assignee, String component, ActionListSort sort) {
    public ActionListFilters {
        statuses = statuses == null ? Set.of(ErrorCaseStatus.NEW, ErrorCaseStatus.ACKNOWLEDGED,
                ErrorCaseStatus.IN_PROGRESS, ErrorCaseStatus.REOPENED) : Set.copyOf(statuses);
        if (statuses.isEmpty()) throw new IllegalArgumentException("statuses must not be empty");
        optionalText(assignee, 100);
        optionalText(component, 50);
        sort = sort == null ? ActionListSort.LAST_SEEN_DESC : sort;
    }

    private static void optionalText(String value, int max) {
        if (value != null && (value.isBlank() || value.length() > max))
            throw new IllegalArgumentException("invalid filter text");
    }
}
