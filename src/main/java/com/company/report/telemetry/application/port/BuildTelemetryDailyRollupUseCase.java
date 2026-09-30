package com.company.report.telemetry.application.port;

import java.time.LocalDate;
import java.util.UUID;

public interface BuildTelemetryDailyRollupUseCase {
    int buildRollup(LocalDate snapshotDate, UUID jobRunId);

    default int buildRollup(LocalDate snapshotDate) {
        return buildRollup(snapshotDate, null);
    }
}
