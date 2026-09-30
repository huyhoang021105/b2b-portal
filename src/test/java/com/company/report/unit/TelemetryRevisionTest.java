package com.company.report.unit;

import com.company.report.telemetry.domain.TelemetryRevision;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TelemetryRevisionTest {

    @Test
    @DisplayName("filterLatestRevisions retains only the highest revision per vehicle and date")
    void shouldFilterOnlyLatestRevisions() {
        LocalDate date1 = LocalDate.of(2026, 9, 23);
        LocalDate date2 = LocalDate.of(2026, 9, 24);

        TelemetryRevision r1v1 = new TelemetryRevision(date1, 101L, 1, 15000.0, 95.0, 32.0, "COMPLETE");
        TelemetryRevision r1v2 = new TelemetryRevision(date1, 101L, 2, 15025.0, 95.0, 32.0, "COMPLETE");
        TelemetryRevision r2v1 = new TelemetryRevision(date1, 102L, 1, 8000.0, 90.0, 30.0, "PARTIAL");
        TelemetryRevision r3v1 = new TelemetryRevision(date2, 101L, 1, 15100.0, 94.8, 31.5, "COMPLETE");

        List<TelemetryRevision> latest = TelemetryRevision.filterLatestRevisions(List.of(r1v1, r1v2, r2v1, r3v1));

        assertEquals(3, latest.size());

        TelemetryRevision latest101Date1 = latest.stream()
                .filter(r -> r.snapshotDate().equals(date1) && r.vehicleId() == 101L)
                .findFirst().orElseThrow();
        assertEquals(2, latest101Date1.revision());
        assertEquals(15025.0, latest101Date1.odometerKm());

        TelemetryRevision latest102Date1 = latest.stream()
                .filter(r -> r.snapshotDate().equals(date1) && r.vehicleId() == 102L)
                .findFirst().orElseThrow();
        assertEquals(1, latest102Date1.revision());

        TelemetryRevision latest101Date2 = latest.stream()
                .filter(r -> r.snapshotDate().equals(date2) && r.vehicleId() == 101L)
                .findFirst().orElseThrow();
        assertEquals(1, latest101Date2.revision());
    }

    @Test
    @DisplayName("createNextRevision increments revision number correctly")
    void shouldCreateNextRevision() {
        LocalDate date = LocalDate.of(2026, 9, 23);
        TelemetryRevision rev1 = new TelemetryRevision(date, 105L, 1, 20000.0, 92.0, 33.0, "PARTIAL");
        TelemetryRevision rev2 = rev1.createNextRevision(20050.0, 92.0, 33.0, "COMPLETE");

        assertEquals(2, rev2.revision());
        assertEquals(20050.0, rev2.odometerKm());
        assertEquals("COMPLETE", rev2.dataStatus());
        assertEquals(rev1.vehicleId(), rev2.vehicleId());
        assertEquals(rev1.snapshotDate(), rev2.snapshotDate());
    }
}
