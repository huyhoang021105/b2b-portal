package com.company.report.unit;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TelemetryDailyRollupTest {

    @Test
    @DisplayName("reportingRate is null when vehiclesTotal is 0")
    void shouldAllowNullReportingRateWhenTotalVehiclesIsZero() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        TelemetryDailyRollup rollup = new TelemetryDailyRollup(
                "tel-empty",
                date,
                ScopePath.parse("vn.empty_tenant"),
                0,
                0,
                0,
                Ratio.from(0L, 0L).orElse(null),
                null,
                0,
                0,
                UUID.randomUUID()
        );

        assertEquals(0, rollup.getVehiclesTotal());
        assertEquals(0, rollup.getVehiclesReporting());
        assertEquals(0, rollup.getVehiclesSilent());
        assertNull(rollup.getReportingRate());
        assertNull(rollup.getAvgSohPct());
    }

    @Test
    @DisplayName("reporting + silent = total invariant is preserved")
    void shouldPreserveReportingAndSilentInvariant() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        TelemetryDailyRollup rollup = new TelemetryDailyRollup(
                "tel-1",
                date,
                ScopePath.parse("vn.gsm_sai_gon"),
                91,
                88,
                3,
                Ratio.from(88L, 91L).orElseThrow(),
                96.4,
                2,
                1,
                UUID.randomUUID()
        );

        assertEquals(91, rollup.getVehiclesTotal());
        assertEquals(88, rollup.getVehiclesReporting());
        assertEquals(3, rollup.getVehiclesSilent());
        assertEquals(rollup.getVehiclesTotal(), rollup.getVehiclesReporting() + rollup.getVehiclesSilent());
        assertEquals(2, rollup.getVehiclesSohBelow80());
        assertEquals(1, rollup.getVehiclesTempAlert());
    }
}
