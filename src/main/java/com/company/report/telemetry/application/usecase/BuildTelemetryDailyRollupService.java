package com.company.report.telemetry.application.usecase;

import com.company.report.telemetry.application.port.BuildTelemetryDailyRollupUseCase;
import com.company.report.telemetry.application.port.TelemetryRepositoryPort;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public class BuildTelemetryDailyRollupService implements BuildTelemetryDailyRollupUseCase {

    private final TelemetryRepositoryPort repositoryPort;

    public BuildTelemetryDailyRollupService(TelemetryRepositoryPort repositoryPort) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
    }

    @Override
    public int buildRollup(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        UUID effectiveRunId = jobRunId != null ? jobRunId : UUID.randomUUID();
        return repositoryPort.executeRollup(snapshotDate, effectiveRunId);
    }
}
