package com.company.report.telemetry.application.usecase;

import com.company.report.shared.application.JobFailureMessage;
import com.company.report.shared.application.port.JobRunRecorder;
import com.company.report.telemetry.application.port.BuildTelemetryDailySnapshotUseCase;
import com.company.report.telemetry.application.port.TelemetrySnapshotRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public class BuildTelemetryDailySnapshotService implements BuildTelemetryDailySnapshotUseCase {

    public static final String JOB_NAME = "telemetry_daily_snapshot";
    private static final Logger log = LoggerFactory.getLogger(BuildTelemetryDailySnapshotService.class);

    private final TelemetrySnapshotRepositoryPort repositoryPort;
    private final JobRunRecorder jobRunRecorder;

    public BuildTelemetryDailySnapshotService(TelemetrySnapshotRepositoryPort repositoryPort,
                                             JobRunRecorder jobRunRecorder) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
    }

    @Override
    public int buildSnapshot(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        boolean managedRun = (jobRunId == null);
        UUID runId = managedRun ? jobRunRecorder.start(JOB_NAME, snapshotDate) : jobRunId;
        int rows;
        try {
            rows = repositoryPort.executeSnapshot(snapshotDate, runId);
            if (managedRun) {
                jobRunRecorder.succeed(runId, rows);
                log.info("job succeeded job_name={} run_id={} target_date={} rows={}", JOB_NAME, runId, snapshotDate, rows);
            }
            return rows;
        } catch (RuntimeException e) {
            if (managedRun) {
                String reason = JobFailureMessage.of(e);
                jobRunRecorder.fail(runId, reason);
                log.error("job failed job_name={} run_id={} target_date={} reason={}", JOB_NAME, runId, snapshotDate, reason);
            }
            throw e;
        }
    }
}
