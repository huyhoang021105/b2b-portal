package com.company.report.telemetry.application.usecase;

import com.company.report.telemetry.application.port.TelemetryDayQueryPort;
import com.company.report.telemetry.domain.*;
import java.util.Objects;

public class TelemetryDayService {
    public static final int MAX_PAGE_SIZE = 200;
    private final TelemetryDayQueryPort queries;

    public TelemetryDayService(TelemetryDayQueryPort queries) { this.queries = Objects.requireNonNull(queries); }
    public TelemetryDayMetric daily(TelemetryDayQuery query) { return queries.daily(query); }

    public TelemetryVehiclePage vehicles(TelemetryDayQuery query, TelemetryStatus status, Long afterVehicleId, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) throw new IllegalArgumentException("page size must be 1..200");
        if (afterVehicleId != null && afterVehicleId < 1) throw new IllegalArgumentException("invalid vehicle position");
        var rows = queries.vehicles(query, status, afterVehicleId, size + 1);
        boolean more = rows.size() > size;
        var items = more ? rows.subList(0, size) : rows;
        return new TelemetryVehiclePage(items, more ? items.get(items.size() - 1).vehicleId() : null);
    }
}
