package com.company.report.fleet.application.usecase;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.FleetDailyRollupQueryPort;
import com.company.report.fleet.application.port.FleetOverviewUseCase;
import com.company.report.fleet.domain.FleetDailyRollup;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public class FleetOverviewService implements FleetOverviewUseCase {

    private final FleetDailyRollupQueryPort queryPort;

    public FleetOverviewService(FleetDailyRollupQueryPort queryPort) {
        this.queryPort = Objects.requireNonNull(queryPort);
    }

    @Override
    public List<FleetDailyRollup> overview(LocalDate snapshotDate, ScopeFilter filter) {
        return queryPort.findByDate(Objects.requireNonNull(snapshotDate), Objects.requireNonNull(filter));
    }
}
