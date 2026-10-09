package com.company.report.errorcase.application.port;

import com.company.report.errorcase.domain.RequestHourlyRollup;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface RequestHourlyRollupUseCase {
    int aggregateHourlyRollup(Instant startHour, Instant endHour);
    int buildDay(LocalDate day);
    List<RequestHourlyRollup> getRollupsByHour(Instant bucketHour);
}
