package com.company.report.unit;

import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.InMemoryJobRunRecorder;
import com.company.report.telemetry.adapter.out.InMemoryTelemetrySnapshotRepositoryAdapter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailySnapshotService;
import com.company.report.telemetry.domain.TelemetryDailySnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildTelemetryDailySnapshotServiceTest {

    @Test
    @DisplayName("buildSnapshot processes daily snapshot with unmanaged jobRunId")
    void shouldBuildSnapshotForDateWithUnmanagedId() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        UUID runId = UUID.randomUUID();

        InMemoryTelemetrySnapshotRepositoryAdapter adapter = new InMemoryTelemetrySnapshotRepositoryAdapter();
        adapter.save(new TelemetryDailySnapshot(
                date,
                1001L,
                1,
                ScopePath.parse("vn.xanh_ha_noi.cau_giay"),
                12000.5,
                96.0,
                34.5,
                "COMPLETE",
                2.0,
                runId
        ));

        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailySnapshotService service = new BuildTelemetryDailySnapshotService(adapter, recorder);
        int processed = service.buildSnapshot(date, runId);

        assertEquals(1, processed);
        var snapshots = adapter.findByDate(date);
        assertEquals(1, snapshots.size());
        assertEquals(1001L, snapshots.get(0).vehicleId());
        assertEquals("COMPLETE", snapshots.get(0).dataStatus());
        // recorder was not used when caller provided runId
        assertEquals(0, recorder.getAllRuns().size());
    }

    @Test
    @DisplayName("buildSnapshot manages JobRunRecorder lifecycle when jobRunId is null")
    void shouldManageJobRunLifecycle() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        InMemoryTelemetrySnapshotRepositoryAdapter adapter = new InMemoryTelemetrySnapshotRepositoryAdapter();
        adapter.save(new TelemetryDailySnapshot(
                date,
                1001L,
                1,
                ScopePath.parse("vn.xanh_ha_noi.cau_giay"),
                12000.5,
                96.0,
                34.5,
                "COMPLETE",
                2.0,
                null
        ));

        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailySnapshotService service = new BuildTelemetryDailySnapshotService(adapter, recorder);
        int processed = service.buildSnapshot(date);

        assertEquals(1, processed);
        assertEquals(1, recorder.getAllRuns().size());
        var entry = recorder.getAllRuns().values().iterator().next();
        assertEquals(BuildTelemetryDailySnapshotService.JOB_NAME, entry.jobName());
        assertEquals(date, entry.targetDate());
        assertEquals("SUCCESS", entry.status());
        assertEquals(1, entry.recordsProcessed());
    }

    @Test
    @DisplayName("buildSnapshot records FAILED in JobRunRecorder when repository fails")
    void shouldRecordFailureWhenExceptionThrown() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        InMemoryTelemetrySnapshotRepositoryAdapter failingAdapter = new InMemoryTelemetrySnapshotRepositoryAdapter() {
            @Override
            public int executeSnapshot(LocalDate snapshotDate, UUID jobRunId) {
                throw new IllegalStateException("Database connection timed out");
            }
        };

        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailySnapshotService service = new BuildTelemetryDailySnapshotService(failingAdapter, recorder);

        assertThrows(IllegalStateException.class, () -> service.buildSnapshot(date));
        assertEquals(1, recorder.getAllRuns().size());
        var entry = recorder.getAllRuns().values().iterator().next();
        assertEquals("FAILED", entry.status());
        assertTrue(entry.errorMessage().contains("IllegalStateException: Database connection timed out"));
    }

    @Test
    @DisplayName("buildSnapshot rejects null snapshot date")
    void shouldRejectNullDate() {
        InMemoryTelemetrySnapshotRepositoryAdapter adapter = new InMemoryTelemetrySnapshotRepositoryAdapter();
        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailySnapshotService service = new BuildTelemetryDailySnapshotService(adapter, recorder);

        assertThrows(NullPointerException.class, () -> service.buildSnapshot(null, UUID.randomUUID()));
    }
}
