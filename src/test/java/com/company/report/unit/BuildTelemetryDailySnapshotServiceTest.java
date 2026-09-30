package com.company.report.unit;

import com.company.report.telemetry.adapter.out.InMemoryTelemetrySnapshotRepositoryAdapter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailySnapshotService;
import com.company.report.telemetry.domain.TelemetryDailySnapshot;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildTelemetryDailySnapshotServiceTest {

    @Test
    @DisplayName("buildSnapshot processes daily snapshot for specified date")
    void shouldBuildSnapshotForDate() {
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

        BuildTelemetryDailySnapshotService service = new BuildTelemetryDailySnapshotService(adapter);
        int processed = service.buildSnapshot(date, runId);

        assertEquals(1, processed);
        var snapshots = adapter.findByDate(date);
        assertEquals(1, snapshots.size());
        assertEquals(1001L, snapshots.get(0).vehicleId());
        assertEquals("COMPLETE", snapshots.get(0).dataStatus());
    }

    @Test
    @DisplayName("buildSnapshot rejects null snapshot date")
    void shouldRejectNullDate() {
        InMemoryTelemetrySnapshotRepositoryAdapter adapter = new InMemoryTelemetrySnapshotRepositoryAdapter();
        BuildTelemetryDailySnapshotService service = new BuildTelemetryDailySnapshotService(adapter);

        assertThrows(NullPointerException.class, () -> service.buildSnapshot(null, UUID.randomUUID()));
    }
}
