package com.company.report.fleet.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * One row of {@code rpt.vehicle_daily_snapshot}: the vehicle's state on {@code snapshotDate} plus the
 * three columns derived by comparing with the day before (decision 006 section 4), see {@link SnapshotDiff}.
 */
public record VehicleDailySnapshot(
        LocalDate snapshotDate,
        VehicleState state,
        int unassignedDays,
        boolean isNew,
        boolean statusChanged) {

    public VehicleDailySnapshot {
        Objects.requireNonNull(snapshotDate, "snapshotDate");
        Objects.requireNonNull(state, "state");
        if (unassignedDays < 0) {
            throw new IllegalArgumentException("unassignedDays must be >= 0, got " + unassignedDays);
        }
        if (state.hasDriver() && unassignedDays != 0) {
            throw new IllegalArgumentException("vehicle " + state.vehicleId() + " has a driver, unassignedDays must be 0");
        }
    }

    public long vehicleId() {
        return state.vehicleId();
    }

    public boolean hasActiveDriver() {
        return state.hasDriver();
    }
}
