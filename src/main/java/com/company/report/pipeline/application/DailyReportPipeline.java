package com.company.report.pipeline.application;

import com.company.report.fleet.application.port.*;
import com.company.report.identityreport.application.port.*;
import com.company.report.shared.application.port.ReportPipeline;
import com.company.report.telemetry.application.port.*;
import com.company.report.errorcase.application.port.RequestHourlyRollupUseCase;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Objects;
import java.util.function.LongSupplier;

public record DailyReportPipeline(DimTenantRefreshUseCase dim, BuildVehicleDailySnapshotUseCase vehicles,
        BuildFleetDailyRollupUseCase fleet, BuildTelemetryDailySnapshotUseCase snapshots,
        BuildTelemetryDailyRollupUseCase telemetry, BuildOrgDailySnapshotUseCase org,
        BuildUserDailySnapshotUseCase users, RequestHourlyRollupUseCase requests,
        Duration budget, LongSupplier nanoTime) implements ReportPipeline {
    public DailyReportPipeline(DimTenantRefreshUseCase dim, BuildVehicleDailySnapshotUseCase vehicles,
            BuildFleetDailyRollupUseCase fleet, BuildTelemetryDailySnapshotUseCase snapshots,
            BuildTelemetryDailyRollupUseCase telemetry, BuildOrgDailySnapshotUseCase org,
            BuildUserDailySnapshotUseCase users) {
        this(dim,vehicles,fleet,snapshots,telemetry,org,users,null,Duration.ofMinutes(5),System::nanoTime);
    }
    /** Compatibility for callers supplying only the original daily snapshot jobs. */
    public DailyReportPipeline(DimTenantRefreshUseCase dim, BuildVehicleDailySnapshotUseCase vehicles,
            BuildFleetDailyRollupUseCase fleet, BuildTelemetryDailySnapshotUseCase snapshots,
            BuildTelemetryDailyRollupUseCase telemetry, BuildOrgDailySnapshotUseCase org,
            BuildUserDailySnapshotUseCase users, Duration budget, LongSupplier nanoTime) {
        this(dim,vehicles,fleet,snapshots,telemetry,org,users,null,budget,nanoTime);
    }
    public DailyReportPipeline {
        if (budget.isZero() || budget.isNegative()) throw new IllegalArgumentException("pipeline budget must be positive");
        Objects.requireNonNull(nanoTime);
    }
    @Override public void run(LocalDate from, LocalDate to) {
        Objects.requireNonNull(from); Objects.requireNonNull(to);
        if (from.isAfter(to)) throw new IllegalArgumentException("from must be <= to");
        long started = nanoTime.getAsLong();
        step(() -> dim.refresh(to),started);
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            LocalDate target = day;
            step(() -> vehicles.build(target),started); step(() -> fleet.build(target),started);
            step(() -> snapshots.buildSnapshot(target,null),started); step(() -> telemetry.buildRollup(target,null),started);
            step(() -> org.build(target),started); step(() -> users.build(target),started);
            if (requests != null) step(() -> requests.buildDay(target),started);
        }
    }
    private void step(Runnable work, long started) {
        if (nanoTime.getAsLong() - started >= budget.toNanos())
            throw new com.company.report.shared.application.OperationsUnavailableException("pipeline execution budget exceeded; use a smaller range");
        work.run();
    }
}
