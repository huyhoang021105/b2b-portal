package com.company.report.identityreport.application.usecase;

import com.company.report.identityreport.application.port.BuildUserDailySnapshotUseCase;
import com.company.report.identityreport.application.port.UserDailySnapshotWriterPort;
import com.company.report.shared.application.JobExecution;
import com.company.report.shared.application.JobNames;
import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Job {@value #JOB_NAME}: builds rpt.user_daily_snapshot for one day (decision 008, Phase 5b).
 * <p>
 * Unlike the other daily jobs it needs no earlier day: no column compares with D-1 and nothing is read
 * from another job's output, so any day can be built on its own, in any order.
 */
public class BuildUserDailySnapshotService implements BuildUserDailySnapshotUseCase {

    public static final String JOB_NAME = JobNames.USER_DAILY_SNAPSHOT;

    private final UserDailySnapshotWriterPort writer;
    private final JobRunRecorder jobRunRecorder;

    public BuildUserDailySnapshotService(UserDailySnapshotWriterPort writer, JobRunRecorder jobRunRecorder) {
        this.writer = Objects.requireNonNull(writer, "writer must not be null");
        this.jobRunRecorder = Objects.requireNonNull(jobRunRecorder, "jobRunRecorder must not be null");
    }

    /** @return number of user rows written for {@code day} */
    @Override
    public int build(LocalDate day) {
        Objects.requireNonNull(day, "day must not be null");
        return JobExecution.run(jobRunRecorder, JOB_NAME, day, runId -> writer.replaceDay(day, runId));
    }
}
