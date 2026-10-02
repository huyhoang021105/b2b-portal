package com.company.report.bootstrap;

import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.identityreport.application.usecase.BuildOrgDailySnapshotService;
import com.company.report.identityreport.application.usecase.BuildUserDailySnapshotService;
import com.company.report.identityreport.application.usecase.DimTenantRefreshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Runs the daily jobs once, for every day of [from, to] in order (decision 008 D5): refresh
 * dim_tenant, then per day the vehicle snapshot, the fleet rollup, the org and the user snapshot.
 * Scheduling is week 4.
 * Any failed job stops the run and fails startup, so a one-shot container exits non-zero.
 */
public class DailyJobsRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DailyJobsRunner.class);

    private final LocalDate from;
    private final LocalDate to;
    private final DimTenantRefreshService dimTenantRefresh;
    private final BuildVehicleDailySnapshotService vehicleSnapshot;
    private final BuildFleetDailyRollupService fleetRollup;
    private final BuildOrgDailySnapshotService orgSnapshot;
    private final BuildUserDailySnapshotService userSnapshot;

    public DailyJobsRunner(LocalDate from, LocalDate to, DimTenantRefreshService dimTenantRefresh,
                           BuildVehicleDailySnapshotService vehicleSnapshot, BuildFleetDailyRollupService fleetRollup,
                           BuildOrgDailySnapshotService orgSnapshot, BuildUserDailySnapshotService userSnapshot) {
        this.from = Objects.requireNonNull(from, "from");
        this.to = Objects.requireNonNull(to, "to");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("jobs.run.to (" + to + ") is before jobs.run.from (" + from + ")");
        }
        this.dimTenantRefresh = Objects.requireNonNull(dimTenantRefresh, "dimTenantRefresh");
        this.vehicleSnapshot = Objects.requireNonNull(vehicleSnapshot, "vehicleSnapshot");
        this.fleetRollup = Objects.requireNonNull(fleetRollup, "fleetRollup");
        this.orgSnapshot = Objects.requireNonNull(orgSnapshot, "orgSnapshot");
        this.userSnapshot = Objects.requireNonNull(userSnapshot, "userSnapshot");
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("daily jobs started from={} to={}", from, to);
        dimTenantRefresh.refresh(to);
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            vehicleSnapshot.build(day);
            fleetRollup.build(day);
            orgSnapshot.build(day);
            userSnapshot.build(day);
        }
        log.info("daily jobs finished from={} to={}", from, to);
    }
}
