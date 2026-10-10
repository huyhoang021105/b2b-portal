package com.company.report.unit;

import com.company.report.alerting.adapter.in.AlertScheduler;
import com.company.report.alerting.application.usecase.AlertEvaluationService;
import com.company.report.alerting.application.usecase.AlertEvaluationService.Summary;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AlertSchedulerTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    /** 09/10 05:00 local: the data rules look at 03/10..08/10 with a 6-day lookback. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-08T22:00:00Z"), HCM);

    private final AlertEvaluationService evaluation = mock(AlertEvaluationService.class);
    private final LockProvider locks = mock(LockProvider.class);
    private final SimpleLock lock = mock(SimpleLock.class);
    private final AlertScheduler scheduler = new AlertScheduler(evaluation, locks, CLOCK, 6, Duration.ofMinutes(10));

    @Test
    @DisplayName("with the lock: data rules over the lookback days up to yesterday, then freshness, then unlock")
    void evaluatesUnderTheLock() {
        when(locks.lock(any())).thenReturn(Optional.of(lock));
        when(evaluation.evaluateDays(any(), any())).thenReturn(new Summary(0, 0, 0));
        when(evaluation.evaluateFreshness()).thenReturn(new Summary(0, 0, 0));

        scheduler.evaluate();

        verify(evaluation).evaluateDays(LocalDate.of(2026, 10, 3), LocalDate.of(2026, 10, 8));
        verify(evaluation).evaluateFreshness();
        verify(lock).unlock();
    }

    @Test
    @DisplayName("lock held by the other replica: nothing is evaluated")
    void skipsWhenTheLockIsBusy() {
        when(locks.lock(any())).thenReturn(Optional.empty());

        scheduler.evaluate();

        verifyNoInteractions(evaluation);
    }

    @Test
    @DisplayName("a failing data-rule pass still runs the freshness rules, nothing escapes, the lock is released")
    void dataFailureStillWatchesThePipeline() {
        when(locks.lock(any())).thenReturn(Optional.of(lock));
        when(evaluation.evaluateDays(any(), any())).thenThrow(new IllegalStateException("rollup read failed"));
        when(evaluation.evaluateFreshness()).thenReturn(new Summary(0, 0, 0));

        assertDoesNotThrow(scheduler::evaluate);

        verify(evaluation).evaluateFreshness();
        verify(lock).unlock();
    }

    @Test
    @DisplayName("a failing freshness pass does not escape either, and the lock is released")
    void freshnessFailureIsContained() {
        when(locks.lock(any())).thenReturn(Optional.of(lock));
        when(evaluation.evaluateDays(any(), any())).thenReturn(new Summary(0, 0, 0));
        when(evaluation.evaluateFreshness()).thenThrow(new IllegalStateException("job log read failed"));

        assertDoesNotThrow(scheduler::evaluate);

        verify(lock).unlock();
    }
}
