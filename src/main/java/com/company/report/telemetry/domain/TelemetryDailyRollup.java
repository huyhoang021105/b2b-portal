package com.company.report.telemetry.domain;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Domain entity representing daily aggregated telemetry metrics for a tenant scope.
 */
public class TelemetryDailyRollup {

    private final String id;
    private final LocalDate rollupDate;
    private final ScopePath scopePath;
    private final int vehiclesTotal;
    private final int vehiclesReporting;
    private final int vehiclesSilent;
    private final Ratio reportingRate;
    private final Double avgSohPct;
    private final int vehiclesSohBelow80;
    private final int vehiclesTempAlert;
    private final UUID jobRunId;

    public TelemetryDailyRollup(String id,
                                LocalDate rollupDate,
                                ScopePath scopePath,
                                int vehiclesTotal,
                                int vehiclesReporting,
                                Ratio reportingRate,
                                Double avgSohPct) {
        this(id, rollupDate, scopePath, vehiclesTotal, vehiclesReporting,
                Math.max(0, vehiclesTotal - vehiclesReporting), reportingRate, avgSohPct, 0, 0, null);
    }

    public TelemetryDailyRollup(String id,
                                LocalDate rollupDate,
                                ScopePath scopePath,
                                int vehiclesTotal,
                                int vehiclesReporting,
                                int vehiclesSilent,
                                Ratio reportingRate,
                                Double avgSohPct,
                                int vehiclesSohBelow80,
                                int vehiclesTempAlert,
                                UUID jobRunId) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.rollupDate = Objects.requireNonNull(rollupDate, "rollupDate must not be null");
        this.scopePath = Objects.requireNonNull(scopePath, "scopePath must not be null");
        this.vehiclesTotal = vehiclesTotal;
        this.vehiclesReporting = vehiclesReporting;
        this.vehiclesSilent = vehiclesSilent;
        this.reportingRate = reportingRate; // Nullable when vehiclesTotal == 0
        this.avgSohPct = avgSohPct;
        this.vehiclesSohBelow80 = vehiclesSohBelow80;
        this.vehiclesTempAlert = vehiclesTempAlert;
        this.jobRunId = jobRunId;
    }

    public String getId() { return id; }
    public LocalDate getRollupDate() { return rollupDate; }
    public ScopePath getScopePath() { return scopePath; }
    public int getVehiclesTotal() { return vehiclesTotal; }
    public int getVehiclesReporting() { return vehiclesReporting; }
    public int getVehiclesSilent() { return vehiclesSilent; }
    public Ratio getReportingRate() { return reportingRate; }
    public Double getAvgSohPct() { return avgSohPct; }
    public int getVehiclesSohBelow80() { return vehiclesSohBelow80; }
    public int getVehiclesTempAlert() { return vehiclesTempAlert; }
    public UUID getJobRunId() { return jobRunId; }
}
