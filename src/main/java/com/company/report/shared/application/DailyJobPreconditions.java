package com.company.report.shared.application;

import com.company.report.shared.application.port.JobRunHistory;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Order checks shared by the daily jobs (decision 008): a job that compares with D-1 needs D-1 built,
 * and a job that reads another job's output needs that output for D. Failing here, instead of computing
 * on, keeps a missing day from silently turning into wrong is_new / unassigned_days or all-zero rows.
 */
public final class DailyJobPreconditions {

    private DailyJobPreconditions() {
    }

    /**
     * @return {@code true} if {@code jobName} succeeded for {@code day - 1} (compare with it), {@code false}
     * if it never succeeded before {@code day} (first day, nothing to compare)
     * @throws IllegalStateException if it ran before but not for {@code day - 1}
     */
    public static boolean previousDayBuilt(JobRunHistory history, String jobName, LocalDate day) {
        Optional<LocalDate> lastBuilt = history.lastSuccessBefore(jobName, Objects.requireNonNull(day, "day"));
        if (lastBuilt.isEmpty()) {
            return false;
        }
        LocalDate previousDay = day.minusDays(1);
        if (!lastBuilt.get().equals(previousDay)) {
            throw new IllegalStateException("missing snapshot for " + previousDay + ": last successful "
                    + jobName + " run is for " + lastBuilt.get() + ", build the days in between first");
        }
        return true;
    }

    /** @throws IllegalStateException unless {@code jobName} succeeded for exactly {@code day} */
    public static void requireBuilt(JobRunHistory history, String jobName, LocalDate day, String what) {
        // "Last success before D+1" is D exactly when the job succeeded for D.
        Optional<LocalDate> lastBuilt = history.lastSuccessBefore(jobName, Objects.requireNonNull(day, "day").plusDays(1));
        if (lastBuilt.isEmpty() || !lastBuilt.get().equals(day)) {
            throw new IllegalStateException("missing " + what + " for " + day + ": run " + jobName
                    + " for that day first");
        }
    }
}
