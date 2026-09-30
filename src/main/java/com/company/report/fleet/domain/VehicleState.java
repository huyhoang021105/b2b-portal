package com.company.report.fleet.domain;

import java.util.Objects;

/**
 * State of one vehicle at the end of a day: the last valid {@code vehicle.state.changed} event
 * before (D+1) 00:00 +07:00, enriched with names and tenant ids (decision 007 section 3, decision 008 D1).
 * Nullable fields are nullable in the contract; {@code driverId == null} means no driver.
 */
public record VehicleState(
        long vehicleId,
        String countryCode,
        Long organizationId,
        long owningTenantId,
        String owningTenantPath,
        String branchPath,
        String vin,
        String licensePlate,
        String modelCode,
        String orgDisplayName,
        VehicleStatus status,
        String statusReason,
        String lockState,
        String syncStatus,
        Long driverId,
        String driverDisplay) {

    public VehicleState {
        Objects.requireNonNull(countryCode, "countryCode");
        Objects.requireNonNull(owningTenantPath, "owningTenantPath");
        Objects.requireNonNull(vin, "vin");
        Objects.requireNonNull(status, "status");
    }

    public boolean hasDriver() {
        return driverId != null;
    }
}
