package com.company.report.telemetry.adapter.in;

import com.company.report.telemetry.domain.TelemetryDailyRollup;

import java.time.LocalDate;

public record TelemetryResponse(
        String id,
        LocalDate rollupDate,
        String scopePath,
        int vehiclesTotal,
        int vehiclesReporting,
        double reportingRatePct,
        Double avgSohPct
) {
    public static TelemetryResponse fromDomain(TelemetryDailyRollup rollup) {
        return new TelemetryResponse(
                rollup.getId(),
                rollup.getRollupDate(),
                rollup.getScopePath().toString(),
                rollup.getVehiclesTotal(),
                rollup.getVehiclesReporting(),
                rollup.getReportingRate().asPercentage().doubleValue(),
                rollup.getAvgSohPct()
        );
    }
}
