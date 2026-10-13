package com.company.report.shared.application;

import java.time.Instant;

/**
 * Version of one dataset (the output of one job) for a range of days.
 * <ul>
 *   <li>Lifecycle, from ops.job_run_log: any run on a day of the range (start, SUCCESS, FAILED, backfill
 *   rewriting the row) changes {@link #token()}, so cache keys and cursors never outlive a rebuild.
 *   {@code finishedRuns} moves when a RUNNING run ends; {@code lastChange} is null without runs.</li>
 *   <li>Committed, from ops.dataset_revision: {@code revision} counts writes of the data that committed (summed
 *   over the range) and {@code committedAt} is the latest one; RUNNING, FAILED or a rollback never move them.
 *   They are the successful-build revision and committed-at watermark of report metadata.</li>
 * </ul>
 */
public record DatasetVersion(long runs, long finishedRuns, Instant lastChange, long revision, Instant committedAt) {

    /** A range the job never ran for. */
    public static final DatasetVersion EMPTY = new DatasetVersion(0, 0, null, 0, null);

    /** Lifecycle only, nothing committed yet. */
    public DatasetVersion(long runs, long finishedRuns, Instant lastChange) {
        this(runs, finishedRuns, lastChange, 0, null);
    }

    /** A run is still RUNNING: rows read now may be replaced at any moment, so they must not be cached. */
    public boolean rebuilding() {
        return runs > finishedRuns;
    }

    /** Compact form for a cache key, e.g. {@code 3.3.1760320812345678}. */
    public String token() {
        long micros = lastChange == null ? 0
                : lastChange.getEpochSecond() * 1_000_000 + lastChange.getNano() / 1_000;
        return runs + "." + finishedRuns + "." + micros;
    }
}
