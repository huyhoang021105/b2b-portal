package com.company.report.telemetry.domain;

import java.util.List;

public record TelemetryVehiclePage(List<TelemetryVehicleItem> items, Long nextVehicleId) {
    public TelemetryVehiclePage { items = List.copyOf(items); }
}
