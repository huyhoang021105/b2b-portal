package com.company.report.unit;

import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.identityreport.application.port.OrgDailySnapshotWriterPort;
import com.company.report.identityreport.application.usecase.BuildOrgDailySnapshotService;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BuildOrgDailySnapshotServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final String JOB = BuildOrgDailySnapshotService.JOB_NAME;
    private static final String VEHICLE_JOB = BuildVehicleDailySnapshotService.JOB_NAME;

    private final OrgDailySnapshotWriterPort writer = mock(OrgDailySnapshotWriterPort.class);
    private final JobRunRecorder recorder = mock(JobRunRecorder.class);
    private final JobRunHistory history = mock(JobRunHistory.class);
    private final BuildOrgDailySnapshotService service = new BuildOrgDailySnapshotService(writer, recorder, history);

    @BeforeEach
    void vehicleSnapshotOfDayExists() {
        when(recorder.start(JOB, DAY)).thenReturn(RUN_ID);
        when(history.lastSuccessBefore(VEHICLE_JOB, DAY.plusDays(1))).thenReturn(Optional.of(DAY));
    }

    @Test
    @DisplayName("no earlier org run: first day, written without comparing to D-1")
    void firstDay() {
        when(history.lastSuccessBefore(JOB, DAY)).thenReturn(Optional.empty());
        when(writer.replaceDay(DAY, false, RUN_ID)).thenReturn(3);

        assertEquals(3, service.build(DAY));
        verify(recorder).succeed(RUN_ID, 3);
    }

    @Test
    @DisplayName("org snapshot of D-1 built: written comparing to D-1 (is_new)")
    void normalDay() {
        when(history.lastSuccessBefore(JOB, DAY)).thenReturn(Optional.of(DAY.minusDays(1)));
        when(writer.replaceDay(DAY, true, RUN_ID)).thenReturn(3);

        assertEquals(3, service.build(DAY));
    }

    @Test
    @DisplayName("vehicle snapshot of D missing: FAILED before writing (vehicle_count would be 0)")
    void failsWithoutVehicleSnapshot() {
        when(history.lastSuccessBefore(VEHICLE_JOB, DAY.plusDays(1))).thenReturn(Optional.of(DAY.minusDays(1)));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> service.build(DAY));

        assertTrue(e.getMessage().startsWith("missing vehicle snapshot for 2026-09-10"));
        verify(writer, never()).replaceDay(any(), anyBoolean(), any());
        verify(recorder).fail(eq(RUN_ID), any());
    }

    @Test
    @DisplayName("earlier org runs but no D-1: FAILED before writing")
    void failsWithoutPreviousOrgDay() {
        when(history.lastSuccessBefore(JOB, DAY)).thenReturn(Optional.of(DAY.minusDays(4)));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> service.build(DAY));

        assertTrue(e.getMessage().startsWith("missing snapshot for 2026-09-09"));
        verify(writer, never()).replaceDay(any(), anyBoolean(), any());
        verify(recorder, never()).succeed(any(), anyInt());
    }
}
