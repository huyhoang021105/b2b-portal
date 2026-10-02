package com.company.report.fleet.application.port;

import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.List;

public interface FleetDailyRollupQueryPort {

    /**
     * Stored rollup of {@code snapshotDate} (written by the fleet_daily_rollup job) for {@code scope} and
     * every tenant node below it, one row per node (nodes without vehicles included), ordered by scope path.
     * Empty if the job has not run for that day.
     */
    List<FleetDailyRollup> findByDate(LocalDate snapshotDate, ScopePath scope);
}
