package com.company.report.fleet.application.port;

import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.List;

public interface FleetOverviewUseCase {

    /** Fleet rollup of one day for {@code scope} and every tenant node below it. */
    List<FleetDailyRollup> overview(LocalDate snapshotDate, ScopePath scope);
}
