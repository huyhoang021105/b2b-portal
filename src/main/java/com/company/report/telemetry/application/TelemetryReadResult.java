package com.company.report.telemetry.application;

import com.company.report.shared.application.DatasetVersion;
import java.time.Instant;

/** Source job versions and rows observed in the same read transaction; with committed ledger metadata. */
public record TelemetryReadResult<T>(T data, Instant readTransactionStartedAt,
        DatasetVersion fleetVersion, DatasetVersion telemetryVersion, String nextCursor) {
    public long revision() { return Math.addExact(fleetVersion.revision(), telemetryVersion.revision()); }
    public Instant dataAsOf() {
        Instant fleet = fleetVersion.committedAt(), telemetry = telemetryVersion.committedAt();
        if (fleet == null) return telemetry;
        return telemetry == null || fleet.isAfter(telemetry) ? fleet : telemetry;
    }
}
