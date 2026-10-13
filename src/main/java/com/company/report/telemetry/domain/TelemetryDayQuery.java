package com.company.report.telemetry.domain;

import com.company.report.access.domain.ScopeFilter;
import java.time.LocalDate;
import java.util.Objects;

public record TelemetryDayQuery(LocalDate day, ScopeFilter scope) {
    public TelemetryDayQuery { Objects.requireNonNull(day, "day"); Objects.requireNonNull(scope, "scope"); }
}
