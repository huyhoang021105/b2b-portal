package com.company.report.ingest.adapter.in.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record IngestEventResponseDto(
        @JsonProperty("status")
        String status,

        @JsonProperty("event_id")
        UUID eventId,

        @JsonProperty("is_duplicate")
        boolean isDuplicate
) {
    public static IngestEventResponseDto of(UUID eventId, boolean isNew) {
        return new IngestEventResponseDto(
                isNew ? "ACCEPTED" : "DUPLICATE_ACCEPTED",
                eventId,
                !isNew
        );
    }
}
