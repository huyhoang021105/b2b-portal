package com.company.report.unit;

import com.company.report.shared.adapter.out.DatasetChangeNotifyingRecorder;
import com.company.report.shared.application.port.DatasetChangeListener;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DatasetChangeNotifyingRecorderTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);
    private static final UUID RUN = UUID.fromString("00000000-0000-0000-0000-000000000042");

    private final JobRunRecorder delegate = mock(JobRunRecorder.class);
    private final DatasetChangeListener listener = mock(DatasetChangeListener.class);
    private final DatasetChangeNotifyingRecorder recorder = new DatasetChangeNotifyingRecorder(delegate, listener,
            Set.of("fleet_daily_rollup"));

    @Test
    @DisplayName("SUCCESS is recorded first, then the job's day is announced as changed")
    void notifiesAfterSuccess() {
        when(delegate.start("fleet_daily_rollup", DAY)).thenReturn(RUN);

        recorder.succeed(recorder.start("fleet_daily_rollup", DAY), 12);

        InOrder order = inOrder(delegate, listener);
        order.verify(delegate).succeed(RUN, 12);
        order.verify(listener).datasetChanged("fleet_daily_rollup", DAY);
    }

    @Test
    @DisplayName("a failed run announces nothing: its data was not committed")
    void failedRunIsSilent() {
        when(delegate.start("fleet_daily_rollup", DAY)).thenReturn(RUN);

        recorder.fail(recorder.start("fleet_daily_rollup", DAY), "boom");

        verify(delegate).fail(RUN, "boom");
        verifyNoInteractions(listener);
    }

    @Test
    @DisplayName("SUCCESS that cannot be recorded announces nothing and the error reaches the job")
    void unrecordedSuccessIsSilent() {
        when(delegate.start("fleet_daily_rollup", DAY)).thenReturn(RUN);
        doThrow(new IllegalStateException("not RUNNING")).when(delegate).succeed(any(), anyInt());
        UUID run = recorder.start("fleet_daily_rollup", DAY);

        assertThrows(IllegalStateException.class, () -> recorder.succeed(run, 1));
        verify(listener, never()).datasetChanged(any(), any());
    }

    @Test
    @DisplayName("a broken listener (cache down) never fails a job that already succeeded")
    void listenerFailureIsSwallowed() {
        when(delegate.start("fleet_daily_rollup", DAY)).thenReturn(RUN);
        doThrow(new IllegalStateException("redis down")).when(listener).datasetChanged(any(), any());
        UUID run = recorder.start("fleet_daily_rollup", DAY);

        assertDoesNotThrow(() -> recorder.succeed(run, 1));
        verify(delegate).succeed(RUN, 1);
    }

    @Test
    @DisplayName("inside an outer transaction the announcement waits for commit, and a rollback cancels it")
    void waitsForOuterCommit() {
        when(delegate.start("fleet_daily_rollup", DAY)).thenReturn(RUN);
        UUID run = recorder.start("fleet_daily_rollup", DAY);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            recorder.succeed(run, 1);
            verifyNoInteractions(listener);

            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            verifyNoInteractions(listener);

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(listener).datasetChanged("fleet_daily_rollup", DAY);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("an unknown run id (started elsewhere) is still recorded, just not announced")
    void unknownRunIsPassedThrough() {
        recorder.succeed(RUN, 3);

        verify(delegate).succeed(RUN, 3);
        verifyNoInteractions(listener);
    }

    @Test
    @DisplayName("a job nobody listens to is passed through and not tracked (backfill bookkeeping rows)")
    void untrackedJobIsNotAnnounced() {
        when(delegate.start("backfill_step", DAY)).thenReturn(RUN);

        recorder.succeed(recorder.start("backfill_step", DAY), 1);

        verify(delegate).succeed(RUN, 1);
        verifyNoInteractions(listener);
        assertEquals(0, recorder.trackedRuns());
    }
}
