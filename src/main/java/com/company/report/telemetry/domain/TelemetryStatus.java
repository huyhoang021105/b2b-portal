package com.company.report.telemetry.domain;

public enum TelemetryStatus {
    OK,
    PARTIAL,
    MISSING,
    STALE,
    COMPLETE,
    MISSING_START,
    MISSING_END,
    NO_DATA,
    INVALID_READING,
    HOLDER_CHANGED;

    public static TelemetryStatus fromString(String status) {
        if (status == null || status.isBlank()) {
            return COMPLETE;
        }
        try {
            return TelemetryStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return COMPLETE;
        }
    }
}
