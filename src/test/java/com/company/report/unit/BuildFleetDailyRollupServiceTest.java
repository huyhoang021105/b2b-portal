package com.company.report.unit;

import com.company.report.fleet.application.port.FleetDailyRollupWriterPort;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BuildFleetDailyRollupServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String SNAPSHOT_JOB = BuildVehicleDailySnapshotService.JOB_NAME;

    private final FleetDailyRollupWriterPort writer = mock(FleetDailyRollupWriterPort.class);
    private final JobRunRecorder recorder = mock(JobRunRecorder.class);
    private final JobRunHistory history = mock(JobRunHistory.class);
    private final BuildFleetDailyRollupService service = new BuildFleetDailyRollupService(writer, recorder, history);

    @BeforeEach
    void startReturnsRunId() {
        when(recorder.start(BuildFleetDailyRollupService.JOB_NAME, DAY)).thenReturn(RUN_ID);
    }

    @Test
    @DisplayName("snapshot of D succeeded: the day is written with the run id and the row count recorded")
    void rollsUpBuiltDay() {
        when(history.lastSuccessBefore(SNAPSHOT_JOB, DAY.plusDays(1))).thenReturn(Optional.of(DAY));
        when(writer.replaceDay(DAY, RUN_ID)).thenReturn(7);

        assertEquals(7, service.build(DAY));
        verify(recorder).succeed(RUN_ID, 7);
    }

    @Test
    @DisplayName("snapshot of D missing (only D-1 built, or nothing): FAILED, nothing written")
    void failsWithoutSnapshotOfTheDay() {
        for (Optional<LocalDate> lastSnapshot : List.of(Optional.of(DAY.minusDays(1)), Optional.<LocalDate>empty())) {
            when(history.lastSuccessBefore(SNAPSHOT_JOB, DAY.plusDays(1))).thenReturn(lastSnapshot);

            assertThrows(IllegalStateException.class, () -> service.build(DAY));
        }
        verify(writer, never()).replaceDay(any(), any());
        verify(recorder, never()).succeed(any(), anyInt());
        verify(recorder, times(2)).fail(eq(RUN_ID), any());
    }
}
