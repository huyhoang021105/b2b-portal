package com.company.report.alerting.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * What ops.job_run_log says about one job.
 *
 * @param lastSuccessDate        latest target_date with a SUCCESS run, null if never
 * @param lastSuccessFinishedAt  finished_at of the latest SUCCESS run, null if never
 * @param lastRunDate            latest target_date of any run (RUNNING, SUCCESS or FAILED), null if never
 * @param consecutiveFailures    FAILED runs since the latest SUCCESS run
 */
public record JobRunSummary(String jobName, LocalDate lastSuccessDate, Instant lastSuccessFinishedAt,
                            LocalDate lastRunDate, int consecutiveFailures) {

    public JobRunSummary {
        Objects.requireNonNull(jobName, "jobName must not be null");
        if (consecutiveFailures < 0) {
            throw new IllegalArgumentException("consecutiveFailures must not be negative");
        }
    }
}
