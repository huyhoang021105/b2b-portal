package com.company.report.unit;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;
import com.company.report.telemetry.adapter.out.InMemoryTelemetryRepositoryAdapter;
import com.company.report.telemetry.application.usecase.TelemetryService;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelemetryServiceTest {

    private final LocalDate targetDate = LocalDate.parse("2026-09-23");

    private final InMemoryTelemetryRepositoryAdapter repositoryAdapter =
            new InMemoryTelemetryRepositoryAdapter(List.of(
                    new TelemetryDailyRollup(
                            "tel-1",
                            targetDate,
                            ScopePath.parse("vn.hn"),
                            100,
                            95,
                            Ratio.from(95L, 100L).orElseThrow(),
                            98.5
                    ),
                    new TelemetryDailyRollup(
                            "tel-2",
                            targetDate,
                            ScopePath.parse("vn.sg"),
                            50,
                            48,
                            Ratio.from(48L, 50L).orElseThrow(),
                            99.1
                    )
            ));

    private final TelemetryService service = new TelemetryService(repositoryAdapter);

    @Test
    @DisplayName("listRollups returns all rollups for a specific date")
    void shouldListRollupsForDate() {
        var rollups = service.listRollups(targetDate);
        assertEquals(2, rollups.size());
    }

    @Test
    @DisplayName("getRollup returns matching rollup for date and scopePath")
    void shouldGetRollupByDateAndScope() {
        var rollup = service.getRollup(targetDate, "vn.hn");
        assertTrue(rollup.isPresent());
        assertEquals(95, rollup.get().getVehiclesReporting());
        assertEquals(98.5, rollup.get().getAvgSohPct());
    }
}
