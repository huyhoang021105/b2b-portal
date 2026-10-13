package com.company.report.shared.application;

import java.time.Instant;

/**
 * Version of what one job wrote for a range of days, read from ops.job_run_log: any run on a day of the range
 * (start, SUCCESS, FAILED, backfill rewriting the row) changes it, so a cache key holding it never serves an
 * older build. {@code finishedRuns} moves when a RUNNING run ends; {@code lastChange} is null without runs.
 */
public record DatasetVersion(long runs, long finishedRuns, Instant lastChange) {

    /** A range the job never ran for. */
    public static final DatasetVersion EMPTY = new DatasetVersion(0, 0, null);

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
