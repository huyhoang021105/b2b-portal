package com.company.report.telemetry.application.port;

import com.company.report.telemetry.domain.*;
import java.util.List;

public interface TelemetryDayQueryPort {
    TelemetryDayMetric daily(TelemetryDayQuery query);
    List<TelemetryVehicleItem> vehicles(TelemetryDayQuery query, TelemetryStatus status, Long afterVehicleId, int limit);
}
