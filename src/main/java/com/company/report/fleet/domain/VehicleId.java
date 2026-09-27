package com.company.report.fleet.domain;

/**
 * Identifier of a vehicle, mirrors {@code biz.vehicle.id} (BIGINT).
 */
public record VehicleId(long value) {

    public VehicleId {
        if (value <= 0) {
            throw new IllegalArgumentException("VehicleId must be positive: " + value);
        }
    }
}
