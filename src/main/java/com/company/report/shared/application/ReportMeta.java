package com.company.report.shared.application;

import java.time.Instant;
import java.util.Objects;

/**
 * Metadata every J1 report response carries (sổ tay tuần 5).
 *
 * @param dataAsOf    finished_at of the job run whose rows are being returned (its job_run_id is on them);
 *                    null if the day has never been built
 * @param generatedAt when this response was produced
 * @param revision    how many times the day has been built successfully: 1 for the first build, +1 for every
 *                    replay or backfill, so a client can tell the numbers may have changed; 0 if never built
 */
public record ReportMeta(Instant dataAsOf, Instant generatedAt, int revision) {

    public ReportMeta {
        Objects.requireNonNull(generatedAt, "generatedAt must not be null");
        if (revision < 0) {
            throw new IllegalArgumentException("revision must not be negative");
        }
    }
}
