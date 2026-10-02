package com.company.report.unit;

import com.company.report.fleet.domain.SnapshotDiff;
import com.company.report.fleet.domain.VehicleDailySnapshot;
import com.company.report.fleet.domain.VehicleState;
import com.company.report.fleet.domain.VehicleStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static com.company.report.fleet.domain.VehicleStatus.MAINTENANCE;
import static com.company.report.fleet.domain.VehicleStatus.OPERATIONAL;
import static com.company.report.fleet.domain.VehicleStatus.RETIRED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnapshotDiffTest {

    private static final LocalDate D0 = LocalDate.of(2026, 9, 1);
    private static final Long DRIVER = 5001L;
    private static final Long NO_DRIVER = null;

    @Test
    @DisplayName("first day: nothing to compare, so is_new/status_changed false and unassigned_days 0")
    void firstDayHasNoDiff() {
        List<VehicleDailySnapshot> rows = SnapshotDiff.firstDay(D0,
                List.of(state(1002, MAINTENANCE, NO_DRIVER), state(1001, OPERATIONAL, DRIVER)));

        assertEquals(List.of(1001L, 1002L), rows.stream().map(VehicleDailySnapshot::vehicleId).toList(),
                "sorted by vehicle id");
        for (VehicleDailySnapshot row : rows) {
            assertFalse(row.isNew());
            assertFalse(row.statusChanged());
            assertEquals(0, row.unassignedDays());
        }
    }

    @Test
    @DisplayName("vehicle in D but not in D-1 is new; one kept from D-1 is not")
    void newVehicle() {
        List<VehicleDailySnapshot> d0 = SnapshotDiff.firstDay(D0, List.of(state(1001, OPERATIONAL, DRIVER)));

        List<VehicleDailySnapshot> d1 = SnapshotDiff.nextDay(D0.plusDays(1),
                List.of(state(1001, OPERATIONAL, DRIVER), state(1002, OPERATIONAL, NO_DRIVER)), d0);

        assertFalse(row(d1, 1001).isNew());
        assertTrue(row(d1, 1002).isNew());
        assertEquals(0, row(d1, 1002).unassignedDays(), "a new vehicle starts its streak at 0");
    }

    @Test
    @DisplayName("D-1 exists but was empty: every vehicle of D is new")
    void emptyPreviousDayMakesEveryoneNew() {
        List<VehicleDailySnapshot> d1 = SnapshotDiff.nextDay(D0.plusDays(1),
                List.of(state(1001, OPERATIONAL, DRIVER)), List.of());

        assertTrue(row(d1, 1001).isNew());
    }

    @Test
    @DisplayName("status_changed only when the status differs from D-1")
    void statusChanged() {
        List<VehicleDailySnapshot> d0 = SnapshotDiff.firstDay(D0,
                List.of(state(1001, OPERATIONAL, DRIVER), state(1002, OPERATIONAL, DRIVER)));

        List<VehicleDailySnapshot> d1 = SnapshotDiff.nextDay(D0.plusDays(1),
                List.of(state(1001, MAINTENANCE, DRIVER), state(1002, OPERATIONAL, DRIVER)), d0);

        assertTrue(row(d1, 1001).statusChanged());
        assertFalse(row(d1, 1002).statusChanged());
    }

    @Test
    @DisplayName("unassigned streak counts 0..9 over 10 days without driver, back to 0 when assigned")
    void unassignedStreak() {
        List<VehicleDailySnapshot> day = SnapshotDiff.firstDay(D0, List.of(state(1001, OPERATIONAL, DRIVER)));
        List<Integer> streak = new ArrayList<>();
        for (int d = 1; d <= 10; d++) {
            day = SnapshotDiff.nextDay(D0.plusDays(d), List.of(state(1001, OPERATIONAL, NO_DRIVER)), day);
            streak.add(row(day, 1001).unassignedDays());
        }
        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), streak);

        day = SnapshotDiff.nextDay(D0.plusDays(11), List.of(state(1001, OPERATIONAL, DRIVER)), day);
        assertEquals(0, row(day, 1001).unassignedDays());

        day = SnapshotDiff.nextDay(D0.plusDays(12), List.of(state(1001, OPERATIONAL, NO_DRIVER)), day);
        assertEquals(0, row(day, 1001).unassignedDays(), "a new streak starts at 0 again");
    }

    @Test
    @DisplayName("deleted then re-created with the same id: new again, streak restarts")
    void deletedThenRecreated() {
        List<VehicleDailySnapshot> d0 = SnapshotDiff.firstDay(D0, List.of(state(1001, OPERATIONAL, NO_DRIVER)));
        List<VehicleDailySnapshot> d1 = SnapshotDiff.nextDay(D0.plusDays(1),
                List.of(state(1001, OPERATIONAL, NO_DRIVER)), d0);
        assertEquals(1, row(d1, 1001).unassignedDays());

        List<VehicleDailySnapshot> d2 = SnapshotDiff.nextDay(D0.plusDays(2), List.of(), d1);
        assertTrue(d2.isEmpty(), "deleted vehicle is not in the snapshot");

        List<VehicleDailySnapshot> d3 = SnapshotDiff.nextDay(D0.plusDays(3),
                List.of(state(1001, MAINTENANCE, NO_DRIVER)), d2);
        assertTrue(row(d3, 1001).isNew());
        assertFalse(row(d3, 1001).statusChanged(), "nothing to compare with on D-1");
        assertEquals(0, row(d3, 1001).unassignedDays());
    }

    @Test
    @DisplayName("rejects rows that are not from D-1 and two states for one vehicle")
    void rejectsInconsistentInput() {
        List<VehicleDailySnapshot> d0 = SnapshotDiff.firstDay(D0, List.of(state(1001, OPERATIONAL, DRIVER)));

        assertThrows(IllegalArgumentException.class,
                () -> SnapshotDiff.nextDay(D0.plusDays(2), List.of(state(1001, OPERATIONAL, DRIVER)), d0));
        assertThrows(IllegalArgumentException.class,
                () -> SnapshotDiff.firstDay(D0, List.of(state(1001, OPERATIONAL, DRIVER), state(1001, RETIRED, DRIVER))));
    }

    private static VehicleDailySnapshot row(List<VehicleDailySnapshot> rows, long vehicleId) {
        return rows.stream().filter(r -> r.vehicleId() == vehicleId).findFirst().orElseThrow();
    }

    private static VehicleState state(long vehicleId, VehicleStatus status, Long driverId) {
        return new VehicleState(vehicleId, "vn", 11L, 3L, "vn.xanh_ha_noi.cau_giay", "vn.xanh_ha_noi.cau_giay",
                "RLLV" + vehicleId, null, null, "DNVT Xanh Ha Noi", status, null, "UNLOCKED", "LINKED",
                driverId, driverId == null ? null : "Nguyen Van An");
    }
}
