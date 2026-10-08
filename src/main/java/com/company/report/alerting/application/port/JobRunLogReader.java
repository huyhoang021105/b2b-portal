package com.company.report.alerting.application.port;

import com.company.report.alerting.domain.JobRunSummary;

/** Read side of ops.job_run_log for the freshness watchdog. */
public interface JobRunLogReader {

    /** Summary of {@code jobName}; all fields empty if the job never ran. */
    JobRunSummary summary(String jobName);
}
