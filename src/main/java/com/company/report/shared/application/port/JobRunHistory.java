package com.company.report.shared.application.port;

import java.time.LocalDate;
import java.util.Optional;

/** Read side of {@code ops.job_run_log}: which business dates a job has already built successfully. */
public interface JobRunHistory {

    /** Latest target_date strictly before {@code date} with a SUCCESS run of {@code jobName}; empty if none. */
    Optional<LocalDate> lastSuccessBefore(String jobName, LocalDate date);
}
