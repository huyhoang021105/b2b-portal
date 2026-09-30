package com.company.report.fleet.domain;

import com.company.report.shared.ScopePath;

import java.time.LocalDate;

/**
 * One row of {@code rpt.fleet_daily_rollup}: fleet counts of a scope (and all its
 * descendants) on one day. Definitions: docs/decisions/006 section 4.
 * <p>
 * The {@code added*}/{@code removed*} fields are {@code null} when the baseline day
 * (D-1 or D-7) has no successful snapshot: "unknown", which is not the same as 0.
 * Driver columns follow decision 008 D6 (drivers effective at the end of D).
 */
public record FleetDailyRollup(
        LocalDate snapshotDate,
        ScopePath scopePath,
        int totalVehicles,
        int operationalCount,
        int maintenanceCount,
        int retiredCount,
        int assignedCount,
        int unassignedCount,
        int unassignedOver7d,
        Integer added1d,
        Integer removed1d,
        Integer added7d,
        Integer removed7d,
        int totalDrivers,
        int driversActive,
        int driversUnassigned
) {
}
