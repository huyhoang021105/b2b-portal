package com.company.report.unit;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.InMemoryJobRunRecorder;
import com.company.report.telemetry.adapter.out.InMemoryTelemetryRepositoryAdapter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailyRollupService;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildTelemetryDailyRollupServiceTest {

    @Test
    @DisplayName("buildRollup computes daily telemetry rollup with unmanaged jobRunId")
    void shouldBuildRollupForDateWithUnmanagedId() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        UUID runId = UUID.randomUUID();

        InMemoryTelemetryRepositoryAdapter adapter = new InMemoryTelemetryRepositoryAdapter(List.of(
                new TelemetryDailyRollup(
                        "tel-1",
                        date,
                        ScopePath.parse("vn"),
                        180,
                        180,
                        0,
                        Ratio.from(180L, 180L).orElse(null),
                        97.5,
                        0,
                        0,
                        runId
                )
        ));

        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailyRollupService service = new BuildTelemetryDailyRollupService(adapter, recorder);
        int count = service.buildRollup(date, runId);

        assertEquals(1, count);
        var rollups = adapter.findByDate(date);
        assertEquals(1, rollups.size());
        assertEquals(180, rollups.get(0).getVehiclesTotal());
        assertEquals(180, rollups.get(0).getVehiclesReporting());
        assertEquals(0, rollups.get(0).getVehiclesSilent());
        assertNotNull(rollups.get(0).getReportingRate());
        assertEquals(runId, rollups.get(0).getJobRunId());
        assertEquals(0, recorder.getAllRuns().size());
    }

    @Test
    @DisplayName("buildRollup manages JobRunRecorder lifecycle when jobRunId is null")
    void shouldManageJobRunLifecycle() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        InMemoryTelemetryRepositoryAdapter adapter = new InMemoryTelemetryRepositoryAdapter(List.of(
                new TelemetryDailyRollup(
                        "tel-1",
                        date,
                        ScopePath.parse("vn"),
                        180,
                        180,
                        0,
                        Ratio.from(180L, 180L).orElse(null),
                        97.5,
                        0,
                        0,
                        null
                )
        ));

        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailyRollupService service = new BuildTelemetryDailyRollupService(adapter, recorder);
        int count = service.buildRollup(date);

        assertEquals(1, count);
        assertEquals(1, recorder.getAllRuns().size());
        var entry = recorder.getAllRuns().values().iterator().next();
        assertEquals(BuildTelemetryDailyRollupService.JOB_NAME, entry.jobName());
        assertEquals(date, entry.targetDate());
        assertEquals("SUCCESS", entry.status());
        assertEquals(1, entry.recordsProcessed());
    }

    @Test
    @DisplayName("buildRollup records FAILED in JobRunRecorder when repository fails")
    void shouldRecordFailureWhenExceptionThrown() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        InMemoryTelemetryRepositoryAdapter failingAdapter = new InMemoryTelemetryRepositoryAdapter() {
            @Override
            public int executeRollup(LocalDate snapshotDate, UUID jobRunId) {
                throw new RuntimeException("Rollup calculation crashed");
            }
        };

        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailyRollupService service = new BuildTelemetryDailyRollupService(failingAdapter, recorder);

        assertThrows(RuntimeException.class, () -> service.buildRollup(date));
        assertEquals(1, recorder.getAllRuns().size());
        var entry = recorder.getAllRuns().values().iterator().next();
        assertEquals("FAILED", entry.status());
        assertTrue(entry.errorMessage().contains("RuntimeException: Rollup calculation crashed"));
    }

    @Test
    @DisplayName("buildRollup rejects null date")
    void shouldRejectNullDate() {
        InMemoryTelemetryRepositoryAdapter adapter = new InMemoryTelemetryRepositoryAdapter();
        InMemoryJobRunRecorder recorder = new InMemoryJobRunRecorder();
        BuildTelemetryDailyRollupService service = new BuildTelemetryDailyRollupService(adapter, recorder);

        assertThrows(NullPointerException.class, () -> service.buildRollup(null, UUID.randomUUID()));
    }
}
