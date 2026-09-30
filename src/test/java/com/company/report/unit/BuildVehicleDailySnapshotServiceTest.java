package com.company.report.unit;

import com.company.report.fleet.application.port.VehicleSnapshotRepositoryPort;
import com.company.report.fleet.application.port.VehicleStateSourcePort;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.domain.VehicleDailySnapshot;
import com.company.report.fleet.domain.VehicleState;
import com.company.report.fleet.domain.VehicleStatus;
import com.company.report.shared.application.port.JobRunHistory;
import com.company.report.shared.application.port.JobRunRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BuildVehicleDailySnapshotServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String JOB = BuildVehicleDailySnapshotService.JOB_NAME;

    private final VehicleStateSourcePort source = mock(VehicleStateSourcePort.class);
    private final VehicleSnapshotRepositoryPort snapshots = mock(VehicleSnapshotRepositoryPort.class);
    private final JobRunRecorder recorder = mock(JobRunRecorder.class);
    private final JobRunHistory history = mock(JobRunHistory.class);
    private final BuildVehicleDailySnapshotService service =
            new BuildVehicleDailySnapshotService(source, snapshots, recorder, history);

    @BeforeEach
    void startReturnsRunId() {
        when(recorder.start(JOB, DAY)).thenReturn(RUN_ID);
    }

    @Test
    @DisplayName("no earlier successful run: first day, D-1 is not read, rows written with the run id")
    void firstDay() {
        when(history.lastSuccessBefore(JOB, DAY)).thenReturn(Optional.empty());
        when(source.statesAt(DAY)).thenReturn(List.of(state(1001, null)));

        int rows = service.build(DAY);

        assertEquals(1, rows);
        verify(snapshots, never()).findByDate(any());
        assertFalse(written().get(0).isNew());
        verify(recorder).succeed(RUN_ID, 1);
    }

    @Test
    @DisplayName("D-1 built: diff against the D-1 rows from the snapshot table")
    void normalDay() {
        when(history.lastSuccessBefore(JOB, DAY)).thenReturn(Optional.of(DAY.minusDays(1)));
        when(snapshots.findByDate(DAY.minusDays(1)))
                .thenReturn(List.of(new VehicleDailySnapshot(DAY.minusDays(1), state(1001, null), 4, false, false)));
        when(source.statesAt(DAY)).thenReturn(List.of(state(1001, null), state(1002, 5001L)));

        service.build(DAY);

        List<VehicleDailySnapshot> rows = written();
        assertEquals(5, rows.get(0).unassignedDays(), "streak continues from D-1");
        assertTrue(rows.get(1).isNew());
        verify(recorder).succeed(RUN_ID, 2);
    }

    @Test
    @DisplayName("earlier runs exist but D-1 is missing: FAILED, nothing read or written")
    void missingPreviousDayFails() {
        when(history.lastSuccessBefore(JOB, DAY)).thenReturn(Optional.of(DAY.minusDays(3)));

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> service.build(DAY));

        assertTrue(e.getMessage().startsWith("missing snapshot for 2026-09-09"));
        verify(recorder).fail(eq(RUN_ID), any());
        verify(recorder, never()).succeed(any(), anyInt());
        verify(source, never()).statesAt(any());
        verify(snapshots, never()).replaceDay(any(), any(), any());
    }

    @SuppressWarnings("unchecked")
    private List<VehicleDailySnapshot> written() {
        ArgumentCaptor<List<VehicleDailySnapshot>> rows = ArgumentCaptor.forClass(List.class);
        verify(snapshots).replaceDay(eq(DAY), rows.capture(), eq(RUN_ID));
        return rows.getValue();
    }

    private static VehicleState state(long vehicleId, Long driverId) {
        return new VehicleState(vehicleId, "vn", 12L, 6L, "vn.gsm_sai_gon.quan_1", "vn.gsm_sai_gon.quan_1",
                "RLLV" + vehicleId, null, null, "DNVT GSM Sai Gon", VehicleStatus.OPERATIONAL, null,
                "UNLOCKED", "LINKED", driverId, null);
    }
}
