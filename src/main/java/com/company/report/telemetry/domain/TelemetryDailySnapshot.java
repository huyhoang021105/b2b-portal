package com.company.report.telemetry.domain;

import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain entity representing daily vehicle telemetry snapshot with revision management.
 */
public record TelemetryDailySnapshot(
        LocalDate snapshotDate,
        long vehicleId,
        int revision,
        ScopePath owningTenantPath,
        Double odoEndKm,
        Double sohPctLast,
        Double cellTempMaxC,
        String dataStatus,
        Double silentHours,
        UUID jobRunId
) {
    public TelemetryDailySnapshot {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        Objects.requireNonNull(owningTenantPath, "owningTenantPath must not be null");
        Objects.requireNonNull(dataStatus, "dataStatus must not be null");
        if (revision < 1) {
            throw new IllegalArgumentException("revision must be >= 1, got: " + revision);
        }
    }
}
