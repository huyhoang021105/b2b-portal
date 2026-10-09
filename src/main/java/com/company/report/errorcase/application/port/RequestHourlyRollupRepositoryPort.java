package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.RequestHourlyRollup;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface RequestHourlyRollupRepositoryPort {
    int executeHourlyRollup(Instant startHour, Instant endHour, UUID jobRunId);
    List<RequestHourlyRollup> findRollupsByHour(Instant bucketHour);
}
