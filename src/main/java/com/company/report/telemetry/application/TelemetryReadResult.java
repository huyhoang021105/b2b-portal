package com.company.report.telemetry.application;

import com.company.report.shared.application.DatasetVersion;
import java.time.Instant;

/** Source job versions and rows observed in the same read transaction; with committed ledger metadata. */
public record TelemetryReadResult<T>(T data, Instant readTransactionStartedAt,
        DatasetVersion fleetVersion, DatasetVersion telemetryVersion, String nextCursor, DatasetVersion projectionVersion) {
    public TelemetryReadResult(T data,Instant started,DatasetVersion fleet,DatasetVersion telemetry,String cursor) {
        this(data,started,fleet,telemetry,cursor,null);
    }
    public long revision() { return projectionVersion==null?Math.addExact(fleetVersion.revision(), telemetryVersion.revision()):projectionVersion.revision(); }
    public Instant dataAsOf() {
        if(projectionVersion!=null) return projectionVersion.committedAt();
        Instant fleet = fleetVersion.committedAt(), telemetry = telemetryVersion.committedAt();
        if (fleet == null) return telemetry;
        return telemetry == null || fleet.isAfter(telemetry) ? fleet : telemetry;
    }
}
