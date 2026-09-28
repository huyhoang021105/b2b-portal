package com.company.report.ingest.domain;

public enum EventType {
    VEHICLE_STATE_CHANGED("vehicle.state.changed"),
    TELEMETRY_PING("telemetry.ping"),
    OPS_ERROR("ops.error");

    private final String code;

    EventType(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static EventType fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("event_type cannot be null or blank");
        }
        for (EventType type : values()) {
            if (type.code.equalsIgnoreCase(code.trim())) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unsupported event_type: " + code);
    }
}
