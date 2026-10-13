package com.company.report.telemetry.application.port;

import com.company.report.shared.ScopePath;
import com.company.report.telemetry.application.TelemetryReadResult;
import com.company.report.telemetry.domain.*;
import java.time.LocalDate;
import java.util.List;

/** Authorizes and reads source versions and data in one snapshot. */
public interface TelemetryReportReadPort {
    TelemetryReadResult<TelemetryDayMetric> daily(long caller, ScopePath scope, LocalDate day);
    TelemetryReadResult<List<TelemetryVehicleItem>> vehicles(long caller, ScopePath scope, LocalDate day,
            TelemetryStatus status, String cursor, int pageSize);
}
