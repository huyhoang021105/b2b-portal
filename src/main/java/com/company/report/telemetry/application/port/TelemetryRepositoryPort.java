package com.company.report.telemetry.application.port;

import com.company.report.telemetry.domain.TelemetryDailyRollup;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TelemetryRepositoryPort {
    List<TelemetryDailyRollup> findByDate(LocalDate date);
    Optional<TelemetryDailyRollup> findByDateAndScopePath(LocalDate date, String scopePath);
    void save(TelemetryDailyRollup rollup);
    default java.util.Map<String,Object> executionMetadata(LocalDate date) { return java.util.Map.of(); }
    int executeRollup(LocalDate snapshotDate, java.util.UUID jobRunId);
}
