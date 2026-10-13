package com.company.report.telemetry.domain;

import com.company.report.shared.Ratio;
import com.company.report.shared.ScopePath;
import java.time.LocalDate;

public record TelemetryDayMetric(LocalDate day, ScopePath scope, long vehiclesTotal, long vehiclesReporting,
                                 long vehiclesSilent, long vehiclesMissing, Ratio reportingRate,
                                 Double avgSohPct, long vehiclesSohBelow80, long vehiclesTempAlert) {}
