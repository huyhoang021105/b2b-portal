package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.domain.ErrorCaseStatus;
import java.util.EnumSet;
import java.util.Set;

/** Parse comma-joined/repeated HTTP status parameters consistently for list and CSV. */
final class ActionListHttpFilters {
    private ActionListHttpFilters() { }
    static Set<ErrorCaseStatus> statuses(String raw) {
        if (raw == null) return null;
        var result = EnumSet.noneOf(ErrorCaseStatus.class);
        try {
            for (String value : raw.split(",", -1)) result.add(ErrorCaseStatus.valueOf(value.trim()));
        } catch (IllegalArgumentException ex) { throw new IllegalArgumentException("invalid status filter"); }
        return result;
    }
}
