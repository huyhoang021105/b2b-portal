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
                regexp = "^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*$",
                message = "tenant_path must be a valid ltree dot-separated path (e.g. vn.xanh_ha_noi.cau_giay)"
        )
        @JsonProperty("tenant_path")
        String tenantPath,

        @NotNull(message = "payload must not be null")
        @JsonProperty("payload")
        Map<String, Object> payload
) {
    public IngestEvent toDomain(ObjectMapper objectMapper) {
        EventType domainType = EventType.fromCode(eventType);
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialize payload to JSON", e);
        }
        return new IngestEvent(eventId, occurredAt, domainType, tenantPath, payloadJson);
    }
}
