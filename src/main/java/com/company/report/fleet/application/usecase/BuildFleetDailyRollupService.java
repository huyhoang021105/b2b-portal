package com.company.report.fleet.application.usecase;

import com.company.report.fleet.application.port.FleetDailyRollupWriterPort;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Job {@value #JOB_NAME}: rolls rpt.vehicle_daily_snapshot of one day up the tenant tree into
 * rpt.fleet_daily_rollup (decision 008, Phase 4).
 * <p>
 * The vehicle snapshot of the same day must have succeeded first: rolling up a day that was never
 * built would store all-zero rows that look like "no vehicle that day".
 */
public class BuildFleetDailyRollupService {

    public static final String JOB_NAME = "fleet_daily_rollup";

    private final FleetDailyRollupWriterPort writer;
    private final JobRunRecorder jobRunRecorder;
    private final JobRunHistory jobRunHistory;

    public BuildFleetDailyRollupService(FleetDailyRollupWriterPort writer, JobRunRecorder jobRunRecorder,
                                        JobRunHistory jobRunHistory) {
        this.writer = Objects.requireNonNull(writer, "writer must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
        this.jobRunHistory = Objects.requireNonNull(jobRunHistory, "jobRunHistory must not be null");
    }

    /** @return number of rollup rows written (one per tenant node) */
    public int build(LocalDate day) {
        Objects.requireNonNull(day, "day must not be null");
        return JobExecution.run(jobRunRecorder, JOB_NAME, day, runId -> {
            requireSnapshotOf(day);
            return writer.replaceDay(day, runId);
        });
    }

    private void requireSnapshotOf(LocalDate day) {
        // "Last success before D+1" is D exactly when the snapshot of D succeeded.
        Optional<LocalDate> lastSnapshot =
                jobRunHistory.lastSuccessBefore(BuildVehicleDailySnapshotService.JOB_NAME, day.plusDays(1));
        if (lastSnapshot.isEmpty() || !lastSnapshot.get().equals(day)) {
            throw new IllegalStateException("missing vehicle snapshot for " + day + ": run "
                    + BuildVehicleDailySnapshotService.JOB_NAME + " for that day first");
        }
    }
}
