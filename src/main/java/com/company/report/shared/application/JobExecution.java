package com.company.report.shared.application;

import com.company.report.shared.application.port.JobRunRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Runs one job inside the ops.job_run_log lifecycle shared by every job (decision 008):
 * start RUNNING, do the work, then SUCCESS with the row count, or FAILED with a short message and
 * rethrow. Failures inside the work are recorded too, so a crashed run never stays RUNNING.
 */
public final class JobExecution {

    /** The job's work; receives the run id (for lineage columns) and returns the rows written. */
    @FunctionalInterface
    public interface Work {
        int run(UUID runId);
    }

    private static final Logger log = LoggerFactory.getLogger(JobExecution.class);

    private JobExecution() {
    }

    public static int run(JobRunRecorder recorder, String jobName, LocalDate targetDate, Work work) {
        Objects.requireNonNull(recorder, "recorder must not be null");
        Objects.requireNonNull(jobName, "jobName must not be null");
        Objects.requireNonNull(targetDate, "targetDate must not be null");
        Objects.requireNonNull(work, "work must not be null");
        UUID runId = recorder.start(jobName, targetDate);
        int rows;
        try {
            rows = work.run(runId);
        } catch (RuntimeException e) {
            String reason = JobFailureMessage.of(e);
            try {
                recorder.fail(runId, reason);
            } catch (RuntimeException recordFailure) {
                // E.g. the DB is gone, so the FAILED update fails too. The job's own error stays the
                // one thrown (it says why the job failed); the recorder's error rides along with it.
                e.addSuppressed(recordFailure);
            }
            log.error("job failed job_name={} run_id={} target_date={} reason={}", jobName, runId, targetDate, reason);
            throw e;
        }
        recorder.succeed(runId, rows);
        log.info("job succeeded job_name={} run_id={} target_date={} rows={}", jobName, runId, targetDate, rows);
        return rows;
    }
}
