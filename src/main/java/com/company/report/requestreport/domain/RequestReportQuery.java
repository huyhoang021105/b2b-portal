package com.company.report.requestreport.domain;

import com.company.report.access.domain.ScopeFilter;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/** Half-open interval; scope must already be resolved from the authenticated caller's grants. */
public record RequestReportQuery(Instant from, Instant to, ScopeFilter scope, String component, String route) {
    public RequestReportQuery {
        Objects.requireNonNull(from, "from is required");
        Objects.requireNonNull(to, "to is required");
        Objects.requireNonNull(scope, "resolved scope is required");
        if (!from.isBefore(to) || Duration.between(from, to).compareTo(Duration.ofDays(31)) > 0)
            throw new IllegalArgumentException("request report range must be positive and at most 31 days");
        if (component != null && (component.isBlank() || component.length() > 50))
            throw new IllegalArgumentException("component must contain 1..50 characters");
        if (route != null && (route.isBlank() || route.length() > 255))
            throw new IllegalArgumentException("route must contain 1..255 characters");
    }
}
