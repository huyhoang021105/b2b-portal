package com.company.report.shared.application.port;

import java.util.Optional;

/**
 * Cache of serialized report results, grouped by the job whose rows they hold. Never throws: when the cache is
 * unavailable {@link #get} is a miss and writes are dropped, so reports are read from PostgreSQL instead.
 * Callers put the dataset version and the caller's effective scope filter into {@code key}.
 */
public interface ReportCache {

    Optional<String> get(String jobName, String key);

    void put(String jobName, String key, String value);

    /** Drops every entry of {@code jobName}. */
    void evictJob(String jobName);
}
