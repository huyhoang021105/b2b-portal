package com.company.report.telemetry.application.port;

import com.company.report.telemetry.domain.TelemetryDailyRollup;
import com.company.report.access.domain.ScopeFilter;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TelemetryQueryUseCase {
    List<TelemetryDailyRollup> listRollups(LocalDate date, ScopeFilter filter);
    List<TelemetryDailyRollup> listRollups(LocalDate date);
    Optional<TelemetryDailyRollup> getRollup(LocalDate date, String scopePath);
}
