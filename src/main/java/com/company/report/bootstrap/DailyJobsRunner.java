package com.company.report.bootstrap;

import com.company.report.fleet.application.port.BuildFleetDailyRollupUseCase;
import com.company.report.fleet.application.port.BuildVehicleDailySnapshotUseCase;
import com.company.report.identityreport.application.port.BuildOrgDailySnapshotUseCase;
import com.company.report.identityreport.application.port.BuildUserDailySnapshotUseCase;
import com.company.report.identityreport.application.port.DimTenantRefreshUseCase;
import com.company.report.telemetry.application.port.BuildTelemetryDailyRollupUseCase;
import com.company.report.telemetry.application.port.BuildTelemetryDailySnapshotUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

import java.time.LocalDate;
import com.company.report.shared.application.port.ReportPipeline;
import com.company.report.pipeline.application.DailyReportPipeline;
import java.util.Objects;

/**
 * Runs the daily jobs of both tracks once, for every day of [from, to] in order (decision 008 D5).
 * Order of decision 006 section 5.2: dim_tenant refresh, then per day the vehicle snapshot (J1),
 * fleet rollup (J1), telemetry snapshot and rollup (J2, which read the vehicle snapshot), org and
 * user snapshot (J1). Scheduling is week 4. Any failed job stops the run and fails startup, so a
 * one-shot container exits non-zero.
 */
public class DailyJobsRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DailyJobsRunner.class);

    /** The jobs, in the order they run each day. */
    public record Jobs(DimTenantRefreshUseCase dimTenantRefresh,
                       BuildVehicleDailySnapshotUseCase vehicleSnapshot,
                       BuildFleetDailyRollupUseCase fleetRollup,
                       BuildTelemetryDailySnapshotUseCase telemetrySnapshot,
                       BuildTelemetryDailyRollupUseCase telemetryRollup,
                       BuildOrgDailySnapshotUseCase orgSnapshot,
                       BuildUserDailySnapshotUseCase userSnapshot) {

        public Jobs {
            Objects.requireNonNull(dimTenantRefresh, "dimTenantRefresh");
            Objects.requireNonNull(vehicleSnapshot, "vehicleSnapshot");
            Objects.requireNonNull(fleetRollup, "fleetRollup");
            Objects.requireNonNull(telemetrySnapshot, "telemetrySnapshot");
            Objects.requireNonNull(telemetryRollup, "telemetryRollup");
            Objects.requireNonNull(orgSnapshot, "orgSnapshot");
            Objects.requireNonNull(userSnapshot, "userSnapshot");
        }
    }

    private final LocalDate from;
    private final LocalDate to;
    private final ReportPipeline pipeline;

    public DailyJobsRunner(LocalDate from, LocalDate to, Jobs jobs) {
        this.from = Objects.requireNonNull(from, "from");
        this.to = Objects.requireNonNull(to, "to");
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("jobs.run.to (" + to + ") is before jobs.run.from (" + from + ")");
        }
        Objects.requireNonNull(jobs, "jobs");
        this.pipeline = new DailyReportPipeline(jobs.dimTenantRefresh(), jobs.vehicleSnapshot(), jobs.fleetRollup(),
                jobs.telemetrySnapshot(), jobs.telemetryRollup(), jobs.orgSnapshot(), jobs.userSnapshot());
    }

    public DailyJobsRunner(LocalDate from, LocalDate to, ReportPipeline pipeline) {
        this.from = Objects.requireNonNull(from);
        this.to = Objects.requireNonNull(to);
        if (to.isBefore(from)) throw new IllegalArgumentException("jobs.run.to is before jobs.run.from");
        this.pipeline = Objects.requireNonNull(pipeline);
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("daily jobs started from={} to={}", from, to);
        pipeline.run(from,to);
        log.info("daily jobs finished from={} to={}", from, to);
    }
}
