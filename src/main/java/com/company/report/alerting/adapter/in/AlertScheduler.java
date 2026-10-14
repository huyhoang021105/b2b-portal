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
 * Evaluates the alert rules on a fixed delay: the data rules over the last {@code lookbackDays} built days,
 * then the freshness rules, each in its own try so a broken data rule never silences F1-F3. A day that got no
 * judgement yet (e.g. telemetry not built) is judged on a later tick; a corrected observation is replayed
 * through the shared durable history store (V25). With two replicas only one
 * evaluates at a time (ShedLock {@value #LOCK_NAME}); the other skips.
 */
public class AlertScheduler {

    public static final String LOCK_NAME = "alert-evaluation";
    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

    private final AlertEvaluationService evaluation;
    private final LockProvider locks;
    private final Clock clock;
    private final int lookbackDays;
    private final Duration lockAtMost;
    private final Runnable additionalRules;

    public AlertScheduler(AlertEvaluationService evaluation, LockProvider locks, Clock clock, int lookbackDays,
                          Duration lockAtMost) {
        this(evaluation,locks,clock,lookbackDays,lockAtMost,()->{});
    }

    public AlertScheduler(AlertEvaluationService evaluation,LockProvider locks,Clock clock,int lookbackDays,
            Duration lockAtMost,Runnable additionalRules) {
        this.additionalRules=Objects.requireNonNull(additionalRules);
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
            try {
                LocalDate yesterday = LocalDate.now(clock).minusDays(1);
                Summary data = evaluation.evaluateDays(yesterday.minusDays(lookbackDays - 1L), yesterday);
                log.info("alert data rules done evaluated={} fired={} resolved={}",
                        data.evaluated(), data.fired(), data.resolved());
            } catch (RuntimeException ex) {
                log.warn("alert data rules failed, freshness rules still run", ex);   // next tick retries
            }
            try { additionalRules.run(); }
            catch(RuntimeException ex) { log.warn("J2 alert rules failed, freshness rules still run",ex); }
            try {
                Summary freshness = evaluation.evaluateFreshness();
                log.info("alert freshness rules done evaluated={} fired={} resolved={}",
                        freshness.evaluated(), freshness.fired(), freshness.resolved());
            } catch (RuntimeException ex) {
                log.warn("alert freshness rules failed", ex);
            }
        } finally {
            lock.get().unlock();
        }
    }
}
