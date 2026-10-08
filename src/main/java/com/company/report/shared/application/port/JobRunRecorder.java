package com.company.report.shared.application.port;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Records the lifecycle of one job run in {@code ops.job_run_log}: RUNNING → SUCCESS | FAILED
 * (decision 006 section 6, decision 008). Each call commits on its own, outside the job's work,
 * so a run that crashes half way still leaves its RUNNING/FAILED row behind.
 */
public interface JobRunRecorder {

    /** Opens a RUNNING row and returns its run id. */
    UUID start(String jobName, LocalDate targetDate);

    /** Merge execution context into the durable run log. */
    void metadata(UUID runId, java.util.Map<String, Object> context);

    /** RUNNING → SUCCESS. Throws {@link IllegalStateException} if the run is not RUNNING. */
    void succeed(UUID runId, int recordsProcessed);

    /**
     * RUNNING → FAILED. {@code errorMessage} must already be shortened and free of payload,
     * see {@code JobFailureMessage}. Throws {@link IllegalStateException} if the run is not RUNNING.
     */
    void fail(UUID runId, String errorMessage);
}
