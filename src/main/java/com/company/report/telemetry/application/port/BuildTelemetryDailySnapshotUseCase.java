package com.company.report.telemetry.application.port;

import java.time.LocalDate;
import java.util.UUID;

public interface BuildTelemetryDailySnapshotUseCase {
    int buildSnapshot(LocalDate snapshotDate, UUID jobRunId);

    default int buildSnapshot(LocalDate snapshotDate) {
        return buildSnapshot(snapshotDate, null);
    }
}
