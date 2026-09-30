package com.company.report.telemetry.application.usecase;

import com.company.report.telemetry.application.port.BuildTelemetryDailySnapshotUseCase;
import com.company.report.telemetry.application.port.TelemetrySnapshotRepositoryPort;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public class BuildTelemetryDailySnapshotService implements BuildTelemetryDailySnapshotUseCase {

    private final TelemetrySnapshotRepositoryPort repositoryPort;

    public BuildTelemetryDailySnapshotService(TelemetrySnapshotRepositoryPort repositoryPort) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
    }

    @Override
    public int buildSnapshot(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        UUID effectiveRunId = jobRunId != null ? jobRunId : UUID.randomUUID();
        return repositoryPort.executeSnapshot(snapshotDate, effectiveRunId);
    }
}
