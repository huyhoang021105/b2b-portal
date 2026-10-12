package com.company.report.telemetry.application.usecase;

import com.company.report.telemetry.application.port.TelemetryQueryUseCase;
import com.company.report.telemetry.application.port.TelemetryRepositoryPort;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import com.company.report.access.domain.ScopeFilter;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class TelemetryService implements TelemetryQueryUseCase {

    private final TelemetryRepositoryPort repositoryPort;

    public TelemetryService(TelemetryRepositoryPort repositoryPort) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
    }

    @Override
    public List<TelemetryDailyRollup> listRollups(LocalDate date, ScopeFilter filter) {
        return repositoryPort.findByDate(date, filter);
    }

    @Override
    public List<TelemetryDailyRollup> listRollups(LocalDate date) {
        return repositoryPort.findByDate(date);
    }

    @Override
    public Optional<TelemetryDailyRollup> getRollup(LocalDate date, String scopePath) {
        return repositoryPort.findByDateAndScopePath(date, scopePath);
    }
}
