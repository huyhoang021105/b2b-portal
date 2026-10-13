package com.company.report.telemetry.domain;

import com.company.report.shared.ScopePath;
import java.time.LocalDate;
import java.util.UUID;

public record TelemetryVehicleItem(LocalDate day, long vehicleId, ScopePath owningTenantPath,
                                   String vin, String licensePlate, Integer telemetryRevision,
                                   TelemetryStatus dataStatus, Double odoEndKm, Double sohPctLast,
                                   Double cellTempMaxC, Double silentHours, UUID jobRunId) {}
