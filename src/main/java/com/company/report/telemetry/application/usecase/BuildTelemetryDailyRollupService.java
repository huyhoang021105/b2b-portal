package com.company.report.telemetry.application.usecase;

import com.company.report.shared.application.JobFailureMessage;
import com.company.report.shared.application.port.JobRunRecorder;
import com.company.report.telemetry.application.port.BuildTelemetryDailyRollupUseCase;
import com.company.report.telemetry.application.port.TelemetryRepositoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

public class BuildTelemetryDailyRollupService implements BuildTelemetryDailyRollupUseCase {

    public static final String JOB_NAME = "telemetry_daily_rollup";
    private static final Logger log = LoggerFactory.getLogger(BuildTelemetryDailyRollupService.class);

    private final TelemetryRepositoryPort repositoryPort;
    private final JobRunRecorder jobRunRecorder;

    public BuildTelemetryDailyRollupService(TelemetryRepositoryPort repositoryPort,
                                           JobRunRecorder jobRunRecorder) {
        this.repositoryPort = Objects.requireNonNull(repositoryPort, "repositoryPort must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
    }

    @Override
    public int buildRollup(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        boolean managedRun = (jobRunId == null);
        UUID runId = managedRun ? jobRunRecorder.start(JOB_NAME, snapshotDate) : jobRunId;
        int rows;
        try {
            var context = repositoryPort.executionMetadata(snapshotDate);
            if (!context.isEmpty()) jobRunRecorder.metadata(runId, context);
            rows = repositoryPort.executeRollup(snapshotDate, runId);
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
