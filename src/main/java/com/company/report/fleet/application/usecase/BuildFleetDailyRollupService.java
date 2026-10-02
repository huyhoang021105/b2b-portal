package com.company.report.fleet.application.usecase;

import com.company.report.fleet.application.port.BuildFleetDailyRollupUseCase;
import com.company.report.fleet.application.port.FleetDailyRollupWriterPort;
import com.company.report.shared.application.DailyJobPreconditions;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Job {@value #JOB_NAME}: rolls rpt.vehicle_daily_snapshot of one day up the tenant tree into
 * rpt.fleet_daily_rollup (decision 008, Phase 4).
 * <p>
 * The vehicle snapshot of the same day must have succeeded first: rolling up a day that was never
 * built would store all-zero rows that look like "no vehicle that day".
 */
public class BuildFleetDailyRollupService implements BuildFleetDailyRollupUseCase {

    public static final String JOB_NAME = JobNames.FLEET_DAILY_ROLLUP;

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
    @Override
    public int build(LocalDate day) {
        Objects.requireNonNull(day, "day must not be null");
        return JobExecution.run(jobRunRecorder, JOB_NAME, day, runId -> {
            DailyJobPreconditions.requireBuilt(jobRunHistory, JobNames.FLEET_VEHICLE_SNAPSHOT, day,
                    "vehicle snapshot");
            return writer.replaceDay(day, runId);
        });
    }
}
