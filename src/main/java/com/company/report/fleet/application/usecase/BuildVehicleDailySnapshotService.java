package com.company.report.fleet.application.usecase;

import com.company.report.fleet.application.port.VehicleSnapshotRepositoryPort;
import com.company.report.fleet.application.port.VehicleStateSourcePort;
import com.company.report.fleet.domain.SnapshotDiff;
import com.company.report.fleet.domain.VehicleDailySnapshot;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Job {@value #JOB_NAME}: builds rpt.vehicle_daily_snapshot for one day (decision 008, Phase 3).
 * <p>
 * The day before must have been built first: without any earlier successful run the day is the first
 * day (nothing to compare); with earlier runs but no D-1 the job fails, because computing on would
 * silently give wrong is_new / unassigned_days. Re-running a day replaces it; later days are not
 * recomputed (backfill is week 4).
 */
public class BuildVehicleDailySnapshotService {

    public static final String JOB_NAME = "fleet_vehicle_snapshot";

    private final VehicleStateSourcePort stateSource;
    private final VehicleSnapshotRepositoryPort snapshots;
    private final JobRunRecorder jobRunRecorder;
    private final JobRunHistory jobRunHistory;

    public BuildVehicleDailySnapshotService(VehicleStateSourcePort stateSource, VehicleSnapshotRepositoryPort snapshots,
                                            JobRunRecorder jobRunRecorder, JobRunHistory jobRunHistory) {
        this.stateSource = Objects.requireNonNull(stateSource, "stateSource must not be null");
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
        this.jobRunHistory = Objects.requireNonNull(jobRunHistory, "jobRunHistory must not be null");
    }

    /** @return number of snapshot rows written for {@code day} */
    public int build(LocalDate day) {
        Objects.requireNonNull(day, "day must not be null");
        return JobExecution.run(jobRunRecorder, JOB_NAME, day, runId -> {
            List<VehicleDailySnapshot> rows = diffWithPreviousDay(day);
            snapshots.replaceDay(day, rows, runId);
            return rows.size();
        });
    }

    private List<VehicleDailySnapshot> diffWithPreviousDay(LocalDate day) {
        LocalDate previousDay = day.minusDays(1);
        Optional<LocalDate> lastBuilt = jobRunHistory.lastSuccessBefore(JOB_NAME, day);
        if (lastBuilt.isEmpty()) {
            return SnapshotDiff.firstDay(day, stateSource.statesAt(day));
        }
        if (!lastBuilt.get().equals(previousDay)) {
            throw new IllegalStateException("missing snapshot for " + previousDay + ": last successful "
                    + JOB_NAME + " run is for " + lastBuilt.get() + ", build the days in between first");
        }
        return SnapshotDiff.nextDay(day, stateSource.statesAt(day), snapshots.findByDate(previousDay));
    }
}
