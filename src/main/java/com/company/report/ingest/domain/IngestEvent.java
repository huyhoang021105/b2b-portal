package com.company.report.ingest.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record IngestEvent(
        UUID eventId,
        Instant occurredAt,
        EventType eventType,
        String tenantPath,
        String payloadJson
) {
    public IngestEvent {
        Objects.requireNonNull(eventId, "eventId must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        Objects.requireNonNull(eventType, "eventType must not be null");
        if (payloadJson == null || payloadJson.isBlank()) {
            throw new IllegalArgumentException("payloadJson must not be null or blank");
        }
    }
}
