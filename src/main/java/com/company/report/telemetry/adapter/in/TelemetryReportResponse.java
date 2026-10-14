package com.company.report.telemetry.adapter.in;

import com.company.report.telemetry.application.TelemetryReadResult;
import com.company.report.telemetry.domain.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public record TelemetryReportResponse<T>(T data, Meta meta) {
    public static <T> TelemetryReportResponse<T> of(T data, TelemetryReadResult<?> read) {
        return new TelemetryReportResponse<>(data, new Meta(read.dataAsOf(), Instant.now(), read.revision(), read.nextCursor(),
                read.readTransactionStartedAt(), Map.of("fleet_vehicle_snapshot", read.fleetVersion().token(),
                "telemetry_daily_snapshot", read.telemetryVersion().token()),
                read.fleetVersion().rebuilding() || read.telemetryVersion().rebuilding(),
                Map.of("fleet_vehicle_snapshot", read.fleetVersion().revision(),
                        "telemetry_daily_snapshot", read.telemetryVersion().revision()),
                read.projectionVersion()==null?"raw":"mv_telemetry_vehicle"));
    }
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Meta(Instant dataAsOf, Instant generatedAt, Long revision, String nextCursor,
            Instant readTransactionStartedAt, Map<String,String> sourceVersions, boolean rebuilding, Map<String,Long> sourceRevisions,String projection) { }
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Daily(LocalDate date, String scopePath, long vehiclesTotal, long vehiclesReporting,
            long vehiclesSilent, long vehiclesMissing, BigDecimal reportingRate, Double avgSohPct,
            @JsonProperty("vehicles_soh_below_80") long vehiclesSohBelow80, long vehiclesTempAlert) {
        public static Daily from(TelemetryDayMetric r) {
            return new Daily(r.day(), r.scope().toString(), r.vehiclesTotal(), r.vehiclesReporting(), r.vehiclesSilent(),
                    r.vehiclesMissing(), r.reportingRate() == null ? null : r.reportingRate().value(),
                    r.avgSohPct(), r.vehiclesSohBelow80(), r.vehiclesTempAlert());
        }
    }
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Vehicle(LocalDate date, long vehicleId, String owningTenantPath, String vin, String licensePlate,
            Integer telemetryRevision, TelemetryStatus dataStatus, Double odoEndKm, Double sohPctLast,
            Double cellTempMaxC, Double silentHours, UUID jobRunId) {
        public static Vehicle from(TelemetryVehicleItem r) {
            return new Vehicle(r.day(), r.vehicleId(), r.owningTenantPath().toString(), r.vin(), r.licensePlate(),
                    r.telemetryRevision(), r.dataStatus(), r.odoEndKm(), r.sohPctLast(), r.cellTempMaxC(), r.silentHours(), r.jobRunId());
        }
    }
}
