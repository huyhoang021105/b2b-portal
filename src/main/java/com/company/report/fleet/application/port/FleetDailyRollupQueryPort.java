package com.company.report.fleet.application.port;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.List;

public interface FleetDailyRollupQueryPort {

    /**
     * Stored rollup of {@code snapshotDate} (written by the fleet_daily_rollup job) for the rows {@code filter}
     * covers: its path and every node below it, or only its path (SELF_ONLY). One row per node, nodes without
     * vehicles included, ordered by scope path. Empty if the job has not run for that day.
     */
    List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopeFilter filter);

    /** Rows of exactly {@code scope} for every day of [from, to] that was built, ordered by day. */
    List<FleetDailyRollup> findTrend(ScopePath scope, LocalDate from, LocalDate to);
}
