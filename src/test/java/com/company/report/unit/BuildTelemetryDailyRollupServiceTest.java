package com.company.report.unit;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;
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
    @DisplayName("buildRollup computes daily telemetry rollup for given date")
    void shouldBuildRollupForDate() {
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

        BuildTelemetryDailyRollupService service = new BuildTelemetryDailyRollupService(adapter);
        int count = service.buildRollup(date, runId);

        assertEquals(1, count);
        var rollups = adapter.findByDate(date);
        assertEquals(1, rollups.size());
        assertEquals(180, rollups.get(0).getVehiclesTotal());
        assertEquals(180, rollups.get(0).getVehiclesReporting());
        assertEquals(0, rollups.get(0).getVehiclesSilent());
        assertNotNull(rollups.get(0).getReportingRate());
        assertEquals(runId, rollups.get(0).getJobRunId());
    }

    @Test
    @DisplayName("buildRollup rejects null date")
    void shouldRejectNullDate() {
        InMemoryTelemetryRepositoryAdapter adapter = new InMemoryTelemetryRepositoryAdapter();
        BuildTelemetryDailyRollupService service = new BuildTelemetryDailyRollupService(adapter);

        assertThrows(NullPointerException.class, () -> service.buildRollup(null, UUID.randomUUID()));
    }
}
