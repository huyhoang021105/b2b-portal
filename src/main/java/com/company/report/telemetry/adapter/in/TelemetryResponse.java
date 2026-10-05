package com.company.report.telemetry.adapter.in;

import com.company.report.telemetry.domain.TelemetryDailyRollup;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.time.LocalDate;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TelemetryResponse(
        String id,
        LocalDate rollupDate,
        String scopePath,
        int vehiclesTotal,
        int vehiclesReporting,
        Double reportingRatePct,
        Double avgSohPct
) {
    public static TelemetryResponse fromDomain(TelemetryDailyRollup rollup) {
        return new TelemetryResponse(
                rollup.getId(),
                rollup.getRollupDate(),
                rollup.getScopePath().toString(),
                rollup.getVehiclesTotal(),
                rollup.getVehiclesReporting(),
                rollup.getReportingRate() == null ? null : rollup.getReportingRate().asPercentage().doubleValue(),
                rollup.getAvgSohPct()
        );
    }
}
