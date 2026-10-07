package com.company.report.ingest.adapter.in.dto;

import com.company.report.ingest.domain.EventType;
import com.company.report.ingest.domain.IngestEvent;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record IngestEventRequestDto(
        @NotNull(message = "event_id must not be null")
        @JsonProperty("event_id")
        UUID eventId,

        @NotNull(message = "occurred_at must not be null")
        @JsonProperty("occurred_at")
        Instant occurredAt,

        @NotBlank(message = "event_type must not be blank")
        @JsonProperty("event_type")
        String eventType,

        @Pattern(
                regexp = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$",
                message = "tenant_path must be lowercase dot-separated labels, e.g. vn.xanh_ha_noi"
        )
        @JsonProperty("tenant_path")
        String tenantPath,

        @NotNull(message = "payload must not be null")
        @JsonProperty("payload")
        Map<String, Object> payload
) {
    public IngestEvent toDomain(ObjectMapper objectMapper) {
        EventType domainType = EventType.fromCode(eventType);
        Object measurementDate = payload.get("measurement_date");
        if (domainType == EventType.TELEMETRY_PING && measurementDate != null
                && !occurredAt.atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate()
                    .toString().equals(measurementDate.toString()))
            throw new IllegalArgumentException("measurement_date must match occurred_at in Asia/Ho_Chi_Minh");
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialize payload to JSON", e);
        }
        return new IngestEvent(eventId, occurredAt, domainType, tenantPath, payloadJson);
    }
}
