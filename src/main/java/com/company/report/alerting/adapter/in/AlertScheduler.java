package com.company.report.alerting.adapter.in;

import com.company.report.alerting.application.usecase.AlertEvaluationService;
import com.company.report.alerting.application.usecase.AlertEvaluationService.Summary;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Evaluates the alert rules on a fixed delay: the data rules over the last {@code lookbackDays} built days
 * (already applied days are ALREADY_SEEN, so a late or re-built day is still picked up), then the freshness
 * rules. With two replicas only one evaluates at a time (ShedLock {@value #LOCK_NAME}); the other skips.
 */
public class AlertScheduler {

    public static final String LOCK_NAME = "alert-evaluation";
    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

    private final AlertEvaluationService evaluation;
    private final LockProvider locks;
    private final Clock clock;
    private final int lookbackDays;
    private final Duration lockAtMost;

    public AlertScheduler(AlertEvaluationService evaluation, LockProvider locks, Clock clock, int lookbackDays,
                          Duration lockAtMost) {
        this.evaluation = Objects.requireNonNull(evaluation, "evaluation must not be null");
        this.locks = Objects.requireNonNull(locks, "locks must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.lockAtMost = Objects.requireNonNull(lockAtMost, "lockAtMost must not be null");
        if (lookbackDays < 1) {
            throw new IllegalArgumentException("lookbackDays must be at least 1, was " + lookbackDays);
        }
        this.lookbackDays = lookbackDays;
    }

    @Scheduled(fixedDelayString = "${alerts.evaluation.interval:PT15M}",
            initialDelayString = "${alerts.evaluation.initial-delay:PT1M}")
    public void evaluate() {
        Optional<SimpleLock> lock = locks.lock(new LockConfiguration(clock.instant(), LOCK_NAME, lockAtMost, Duration.ZERO));
        if (lock.isEmpty()) {
            log.info("alert evaluation skipped reason=lock_busy");
            return;
        }
        try {
            LocalDate yesterday = LocalDate.now(clock).minusDays(1);
            Summary data = evaluation.evaluateDays(yesterday.minusDays(lookbackDays - 1L), yesterday);
            Summary freshness = evaluation.evaluateFreshness();
            log.info("alert evaluation done data_evaluated={} data_fired={} data_resolved={} "
                            + "freshness_fired={} freshness_resolved={}", data.evaluated(), data.fired(),
                    data.resolved(), freshness.fired(), freshness.resolved());
        } catch (RuntimeException ex) {
            // The next tick retries. The pipeline itself is watched by F1-F3, not by this loop.
            log.warn("alert evaluation failed", ex);
        } finally {
            lock.get().unlock();
        }
    }
}
