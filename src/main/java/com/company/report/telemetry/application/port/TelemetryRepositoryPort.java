package com.company.report.telemetry.application.port;

import com.company.report.telemetry.domain.TelemetryDailyRollup;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TelemetryRepositoryPort {
    List<TelemetryDailyRollup> findByDate(LocalDate date);
    Optional<TelemetryDailyRollup> findByDateAndScopePath(LocalDate date, String scopePath);
    void save(TelemetryDailyRollup rollup);
    int executeRollup(LocalDate snapshotDate, java.util.UUID jobRunId);
}
