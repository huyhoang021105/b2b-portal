package com.company.report.fleet.domain;

/**
 * One vehicle of GET /reports/vehicles, from rpt.vehicle_daily_snapshot. No driver name: driver_id only
 * (personal data stays out of the report API).
 */
public record VehicleListItem(long vehicleId, String vin, String licensePlate, VehicleStatus status,
                              String owningTenantPath, String branchPath, Long driverId, int unassignedDays,
                              boolean isNew, boolean statusChanged) {
}
