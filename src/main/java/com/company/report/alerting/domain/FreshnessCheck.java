package com.company.report.alerting.domain;

import com.company.report.alerting.domain.JobFreshness.Status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * Freshness watchdog (sổ tay tuần 6): from the job log and the clock, is the data late, is the job failing,
 * did it run at all. Pure, so every boundary (just before / after the SLA, midnight) is unit-tested.
 * <p>
 * The three rules do not double-count one outage: if nothing started, only F3 (not run) fires and F1 (late)
 * gives no judgement; once a run exists but the data is still not there at the SLA, F1 fires.
 */
public final class FreshnessCheck {

    /** Failed runs in a row that make a job FAILING (rule F2). */
    public static final int FAILURES_TO_ALERT = 2;

    private FreshnessCheck() {
    }

    public static JobFreshness check(FreshnessPolicy policy, JobRunSummary job, Instant now) {
        Objects.requireNonNull(policy, "policy must not be null");
        Objects.requireNonNull(job, "job must not be null");
        Objects.requireNonNull(now, "now must not be null");

        ZonedDateTime local = now.atZone(policy.zone());
        ZonedDateTime scheduled = local.toLocalDate().atTime(policy.scheduledAt()).atZone(policy.zone());
        LocalDate today = local.toLocalDate();
        LocalDate expected = local.isBefore(scheduled.plus(policy.sla())) ? today.minusDays(2) : today.minusDays(1);
        LocalDate mustHaveStarted = local.isBefore(scheduled.plus(policy.startGrace()))
                ? today.minusDays(2) : today.minusDays(1);

        boolean built = job.lastSuccessDate() != null && !job.lastSuccessDate().isBefore(expected);
        boolean started = job.lastRunDate() != null && !job.lastRunDate().isBefore(mustHaveStarted);
        boolean failing = job.consecutiveFailures() >= FAILURES_TO_ALERT;

        Signal late = built ? Signal.OK : started ? Signal.BREACH : Signal.ABSENT;
        Signal failingSignal = failing ? Signal.BREACH : Signal.OK;
        Signal notRun = started ? Signal.OK : Signal.ABSENT;

        Status status;
        if (!started) {
            status = Status.NOT_RUN;
        } else if (failing) {
            status = Status.FAILING;
        } else if (!built) {
            status = Status.LATE;
        } else {
            status = Status.OK;
        }
        return new JobFreshness(job.jobName(), status, expected, job.lastSuccessDate(), job.lastSuccessFinishedAt(),
                dataAgeHours(policy, job.lastSuccessDate(), now), job.consecutiveFailures(),
                late, failingSignal, notRun);
    }

    /** Hours from the end of {@code day} (next midnight, local) to {@code now}; null if never built. */
    private static Long dataAgeHours(FreshnessPolicy policy, LocalDate day, Instant now) {
        if (day == null) {
            return null;
        }
        Instant endOfDay = day.plusDays(1).atStartOfDay(policy.zone()).toInstant();
        return Duration.between(endOfDay, now).toHours();
    }
}
