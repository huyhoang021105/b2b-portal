package com.company.report.errorcase.domain;

import com.company.report.access.domain.ScopeFilter;
import java.util.Objects;
import java.util.Set;

/** Scope must already be resolved against the authenticated caller's grants. */
public record ActionListQuery(ScopeFilter scope, Set<ErrorCaseStatus> statuses, ErrorSeverity severity,
                              String assignee, String component, ActionListSort sort) {
    public ActionListQuery {
        Objects.requireNonNull(scope, "scope");
        var filters = new ActionListFilters(statuses, severity, assignee, component, sort);
        statuses = filters.statuses();
        sort = filters.sort();
    }

    public ActionListFilters filters() {
        return new ActionListFilters(statuses, severity, assignee, component, sort);
    }
}
