package com.company.report.telemetry.domain;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Domain entity representing daily aggregated telemetry metrics for a tenant scope.
 */
public class TelemetryDailyRollup {

    private final String id;
    private final LocalDate rollupDate;
    private final ScopePath scopePath;
    private final int vehiclesTotal;
    private final int vehiclesReporting;
    private final Ratio reportingRate;
    private final Double avgSohPct;

    public TelemetryDailyRollup(String id,
                                LocalDate rollupDate,
                                ScopePath scopePath,
                                int vehiclesTotal,
                                int vehiclesReporting,
                                Ratio reportingRate,
                                Double avgSohPct) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.rollupDate = Objects.requireNonNull(rollupDate, "rollupDate must not be null");
        this.scopePath = Objects.requireNonNull(scopePath, "scopePath must not be null");
        this.vehiclesTotal = vehiclesTotal;
        this.vehiclesReporting = vehiclesReporting;
        this.reportingRate = Objects.requireNonNull(reportingRate, "reportingRate must not be null");
        this.avgSohPct = avgSohPct;
    }

    public String getId() { return id; }
    public LocalDate getRollupDate() { return rollupDate; }
    public ScopePath getScopePath() { return scopePath; }
    public int getVehiclesTotal() { return vehiclesTotal; }
    public int getVehiclesReporting() { return vehiclesReporting; }
    public Ratio getReportingRate() { return reportingRate; }
    public Double getAvgSohPct() { return avgSohPct; }
}
