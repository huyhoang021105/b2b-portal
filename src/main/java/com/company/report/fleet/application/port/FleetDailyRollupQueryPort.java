package com.company.report.fleet.application.port;

import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.List;

public interface FleetDailyRollupQueryPort {

    /**
     * Rollup of {@code snapshotDate} for {@code scope} and every tenant node below it,
     * one row per node (nodes without vehicles included), ordered by scope path.
     */
    List<FleetDailyRollup> computeForDate(LocalDate snapshotDate, ScopePath scope);
}
