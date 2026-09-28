package com.company.report.errorcase.application.usecase;

import com.company.report.errorcase.application.port.RequestHourlyRollupRepositoryPort;
import com.company.report.errorcase.application.port.RequestHourlyRollupUseCase;
import com.company.report.errorcase.domain.RequestHourlyRollup;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class RequestHourlyRollupService implements RequestHourlyRollupUseCase {

    private final RequestHourlyRollupRepositoryPort repositoryPort;

    public RequestHourlyRollupService(RequestHourlyRollupRepositoryPort repositoryPort) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
    }

    @Override
    public int aggregateHourlyRollup(Instant startHour, Instant endHour) {
        return repositoryPort.executeHourlyRollup(startHour, endHour);
    }

    @Override
    public List<RequestHourlyRollup> getRollupsByHour(Instant bucketHour) {
        return repositoryPort.findRollupsByHour(bucketHour);
    }
}
