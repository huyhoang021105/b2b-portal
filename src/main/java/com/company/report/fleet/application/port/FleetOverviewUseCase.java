package com.company.report.fleet.application.port;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.List;

public interface FleetOverviewUseCase {

    /** Fleet rollup of one day for the scope rows the caller's {@code filter} lets through. */
    List<FleetDailyRollup> overview(LocalDate snapshotDate, ScopeFilter filter);

    /** The rollup row of exactly {@code scope} for every built day of [from, to], oldest first. */
    List<FleetDailyRollup> trend(ScopePath scope, LocalDate from, LocalDate to);
}
