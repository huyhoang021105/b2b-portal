package com.company.report.fleet.adapter.in.dto;

import com.company.report.fleet.domain.FleetDailyRollup;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDate;

/** One scope row, with the contract's column names (snake_case) so API and table read the same. */
public record FleetOverviewResponse(
        @JsonProperty("snapshot_date") LocalDate snapshotDate,
        @JsonProperty("scope_path") String scopePath,
        @JsonProperty("total_vehicles") int totalVehicles,
        @JsonProperty("operational_count") int operationalCount,
        @JsonProperty("maintenance_count") int maintenanceCount,
        @JsonProperty("retired_count") int retiredCount,
        @JsonProperty("assigned_count") int assignedCount,
        @JsonProperty("unassigned_count") int unassignedCount,
        @JsonProperty("unassigned_over_7d") int unassignedOver7d,
        @JsonProperty("added_1d") Integer added1d,
        @JsonProperty("removed_1d") Integer removed1d,
        @JsonProperty("added_7d") Integer added7d,
        @JsonProperty("removed_7d") Integer removed7d
) {
    public static FleetOverviewResponse fromDomain(FleetDailyRollup r) {
        return new FleetOverviewResponse(r.snapshotDate(), r.scopePath().toString(), r.totalVehicles(),
                r.operationalCount(), r.maintenanceCount(), r.retiredCount(), r.assignedCount(),
                r.unassignedCount(), r.unassignedOver7d(), r.added1d(), r.removed1d(), r.added7d(), r.removed7d());
    }
}
