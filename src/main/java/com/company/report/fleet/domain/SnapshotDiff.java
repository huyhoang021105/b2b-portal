package com.company.report.fleet.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Derives {@code is_new}, {@code status_changed} and {@code unassigned_days} of day D from the vehicle
 * states of D and the snapshot rows of D-1 only, never from older events (decision 006 section 4):
 * <ul>
 *   <li>{@code is_new}: the vehicle is in D but not in D-1. On the first day there is no D-1, so false.
 *       A vehicle deleted and re-created with the same id is new again on the day it comes back.</li>
 *   <li>{@code status_changed}: the vehicle is in both days with a different status.</li>
 *   <li>{@code unassigned_days}: 0 with a driver; without a driver, the D-1 value + 1 if the vehicle had
 *       no driver on D-1 either, otherwise 0 (first day of the streak, new vehicle, or first day).</li>
 * </ul>
 */
public final class SnapshotDiff {

    private SnapshotDiff() {
    }

    /** First day ever built: nothing to compare with. */
    public static List<VehicleDailySnapshot> firstDay(LocalDate day, List<VehicleState> states) {
        return build(day, states, null);
    }

    /** Normal day: {@code previousDay} are all snapshot rows of {@code day - 1} (may be empty). */
    public static List<VehicleDailySnapshot> nextDay(LocalDate day, List<VehicleState> states,
                                                     List<VehicleDailySnapshot> previousDay) {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(previousDay, "previousDay");
        Map<Long, VehicleDailySnapshot> before = new HashMap<>();
        for (VehicleDailySnapshot row : previousDay) {
            if (!row.snapshotDate().equals(day.minusDays(1))) {
                throw new IllegalArgumentException("previous row of vehicle " + row.vehicleId()
                        + " is dated " + row.snapshotDate() + ", expected " + day.minusDays(1));
            }
            before.put(row.vehicleId(), row);
        }
        return build(day, states, before);
    }

    // before == null: first day (no D-1 at all); empty map: D-1 exists but had no vehicle.
    private static List<VehicleDailySnapshot> build(LocalDate day, List<VehicleState> states,
                                                    Map<Long, VehicleDailySnapshot> before) {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(states, "states");
        if (states.stream().map(VehicleState::vehicleId).distinct().count() != states.size()) {
            throw new IllegalArgumentException("more than one state for the same vehicle on " + day);
        }
        return states.stream()
                .sorted(Comparator.comparingLong(VehicleState::vehicleId))
                .map(state -> diff(day, state, before))
                .toList();
    }

    private static VehicleDailySnapshot diff(LocalDate day, VehicleState state, Map<Long, VehicleDailySnapshot> before) {
        VehicleDailySnapshot yesterday = before == null ? null : before.get(state.vehicleId());
        boolean isNew = before != null && yesterday == null;
        boolean statusChanged = yesterday != null && yesterday.state().status() != state.status();
        int unassignedDays;
        if (state.hasDriver()) {
            unassignedDays = 0;
        } else if (yesterday != null && !yesterday.hasActiveDriver()) {
            unassignedDays = yesterday.unassignedDays() + 1;
        } else {
            unassignedDays = 0;
        }
        return new VehicleDailySnapshot(day, state, unassignedDays, isNew, statusChanged);
    }
}
