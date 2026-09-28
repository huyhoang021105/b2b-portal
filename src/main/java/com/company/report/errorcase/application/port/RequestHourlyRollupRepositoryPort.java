package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.RequestHourlyRollup;

import java.time.Instant;
import java.util.List;

public interface RequestHourlyRollupRepositoryPort {
    int executeHourlyRollup(Instant startHour, Instant endHour);
    List<RequestHourlyRollup> findRollupsByHour(Instant bucketHour);
}
