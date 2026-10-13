package com.company.report.telemetry.application;

import com.company.report.shared.application.DatasetVersion;
import java.time.Instant;

/** Source job versions and rows observed in the same read transaction; not a commit watermark. */
public record TelemetryReadResult<T>(T data, Instant readTransactionStartedAt,
        DatasetVersion fleetVersion, DatasetVersion telemetryVersion, String nextCursor) { }
