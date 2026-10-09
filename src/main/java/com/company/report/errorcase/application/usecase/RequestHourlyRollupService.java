package com.company.report.errorcase.application.usecase;

import com.company.report.errorcase.application.port.RequestHourlyRollupRepositoryPort;
import com.company.report.errorcase.application.port.RequestHourlyRollupUseCase;
import com.company.report.errorcase.domain.RequestHourlyRollup;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class RequestHourlyRollupService implements RequestHourlyRollupUseCase {
    public static final String JOB_NAME = "request_hourly_rollup";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final RequestHourlyRollupRepositoryPort repositoryPort;
    private final JobRunRecorder recorder;

    public RequestHourlyRollupService(RequestHourlyRollupRepositoryPort repositoryPort, JobRunRecorder recorder) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.recorder = Objects.requireNonNull(recorder, "recorder must not be null");
    }

    @Override
    public int aggregateHourlyRollup(Instant startHour, Instant endHour) {
        Objects.requireNonNull(startHour); Objects.requireNonNull(endHour);
        if (!startHour.isBefore(endHour)) throw new IllegalArgumentException("startHour must be before endHour");
        return JobExecution.run(recorder, JOB_NAME, startHour.atZone(ZONE).toLocalDate(), run -> {
            recorder.metadata(run, Map.of("from", startHour.toString(), "to", endHour.toString(), "timezone", ZONE.getId()));
            return repositoryPort.executeHourlyRollup(startHour, endHour, run);
        });
    }

    @Override public int buildDay(LocalDate day) {
        Objects.requireNonNull(day);
        return aggregateHourlyRollup(day.atStartOfDay(ZONE).toInstant(), day.plusDays(1).atStartOfDay(ZONE).toInstant());
    }

    @Override
    public List<RequestHourlyRollup> getRollupsByHour(Instant bucketHour) {
        return repositoryPort.findRollupsByHour(bucketHour);
    }
}
