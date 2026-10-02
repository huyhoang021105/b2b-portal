package com.company.report.identityreport.application.usecase;

import com.company.report.identityreport.application.port.BuildOrgDailySnapshotUseCase;
import com.company.report.identityreport.application.port.OrgDailySnapshotWriterPort;
import com.company.report.shared.application.DailyJobPreconditions;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Job {@value #JOB_NAME}: builds rpt.org_daily_snapshot for one day (decision 008, Phase 5a).
 * <p>
 * Needs the vehicle snapshot of D (vehicle_count) and, for is_new, the org snapshot of D-1, with the same
 * rule as the vehicle snapshot: no earlier run means first day, earlier runs without D-1 fail the job.
 */
public class BuildOrgDailySnapshotService implements BuildOrgDailySnapshotUseCase {

    public static final String JOB_NAME = JobNames.ORG_DAILY_SNAPSHOT;

    private final OrgDailySnapshotWriterPort writer;
    private final JobRunRecorder jobRunRecorder;
    private final JobRunHistory jobRunHistory;

    public BuildOrgDailySnapshotService(OrgDailySnapshotWriterPort writer, JobRunRecorder jobRunRecorder,
                                        JobRunHistory jobRunHistory) {
        this.writer = Objects.requireNonNull(writer, "writer must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
        this.jobRunHistory = Objects.requireNonNull(jobRunHistory, "jobRunHistory must not be null");
    }

    /** @return number of org rows written for {@code day} */
    @Override
    public int build(LocalDate day) {
        Objects.requireNonNull(day, "day must not be null");
        return JobExecution.run(jobRunRecorder, JOB_NAME, day, runId -> {
            DailyJobPreconditions.requireBuilt(jobRunHistory, JobNames.FLEET_VEHICLE_SNAPSHOT, day,
                    "vehicle snapshot");
            boolean compareWithPreviousDay = DailyJobPreconditions.previousDayBuilt(jobRunHistory, JOB_NAME, day);
            return writer.replaceDay(day, compareWithPreviousDay, runId);
        });
    }
}
