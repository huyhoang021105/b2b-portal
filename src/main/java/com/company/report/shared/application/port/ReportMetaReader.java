package com.company.report.shared.application.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

/** Read side of ops.job_run_log for report metadata. */
public interface ReportMetaReader {

    /** Latest SUCCESS of {@code jobName} for {@code day} and how many SUCCESS runs that day has; empty if none. */
    Optional<Build> lastBuild(String jobName, LocalDate day);

    record Build(Instant finishedAt, int successfulRuns) {
    }
}
