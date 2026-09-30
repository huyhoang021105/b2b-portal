package com.company.report.fleet.domain;

/**
 * Vehicle status of the {@code vehicle.state.changed} contract (decision 007 section 3).
 * Events with any other value are rejected before a snapshot is built.
 */
public enum VehicleStatus {
    OPERATIONAL,
    MAINTENANCE,
    RETIRED
}
