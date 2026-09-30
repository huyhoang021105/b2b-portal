package com.company.report.telemetry.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Domain record and helper representing telemetry revision management for late-arriving data.
 * When telemetry arrives on day D+1 for day D, a new revision is created instead of overwriting history.
 */
public record TelemetryRevision(
        LocalDate snapshotDate,
        long vehicleId,
        int revision,
        double odometerKm,
        double sohPct,
        double cellTempMax,
        String dataStatus
) {
    public TelemetryRevision {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        Objects.requireNonNull(dataStatus, "dataStatus must not be null");
        if (revision < 1) {
            throw new IllegalArgumentException("revision must be >= 1, got: " + revision);
        }
    }

    /**
     * Create the next revision for late-arriving telemetry on the same snapshot date and vehicle.
     */
    public TelemetryRevision createNextRevision(double newOdometerKm, double newSohPct, double newCellTempMax, String newDataStatus) {
        return new TelemetryRevision(
                this.snapshotDate,
                this.vehicleId,
                this.revision + 1,
                newOdometerKm,
                newSohPct,
                newCellTempMax,
                newDataStatus != null ? newDataStatus : this.dataStatus
        );
    }

    /**
     * Filters a list of telemetry revisions to keep only the highest (latest) revision for each vehicle per snapshot date.
     */
    public static List<TelemetryRevision> filterLatestRevisions(List<TelemetryRevision> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        record Key(LocalDate date, long vehicleId) {}
        Map<Key, TelemetryRevision> latestMap = records.stream()
                .collect(Collectors.toMap(
                        r -> new Key(r.snapshotDate(), r.vehicleId()),
                        r -> r,
                        (existing, candidate) -> candidate.revision() > existing.revision() ? candidate : existing
                ));
        return latestMap.values().stream()
                .sorted(Comparator.comparing(TelemetryRevision::snapshotDate).thenComparingLong(TelemetryRevision::vehicleId))
                .toList();
    }
}
