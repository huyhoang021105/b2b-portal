package com.company.report.telemetry.application.port;

import com.company.report.telemetry.domain.TelemetryDailySnapshot;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface TelemetrySnapshotRepositoryPort {
    int executeSnapshot(LocalDate snapshotDate, UUID jobRunId);
    List<TelemetryDailySnapshot> findByDate(LocalDate snapshotDate);
}
