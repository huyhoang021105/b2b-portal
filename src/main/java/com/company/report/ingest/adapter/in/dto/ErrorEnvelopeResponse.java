package com.company.report.ingest.adapter.in.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record ErrorEnvelopeResponse(
        @JsonProperty("status")
        int status,

        @JsonProperty("error")
        String error,

        @JsonProperty("message")
        String message,

        @JsonProperty("errors")
        List<String> errors,

        @JsonProperty("trace_id")
        String traceId,

        @JsonProperty("timestamp")
        Instant timestamp
) {
    public static ErrorEnvelopeResponse unprocessableEntity(String message, List<String> errors, String traceId) {
        return new ErrorEnvelopeResponse(
                422,
                "Unprocessable Entity",
                message,
                errors,
                traceId,
                Instant.now()
        );
    }

    public static ErrorEnvelopeResponse internalError(String traceId) {
        return new ErrorEnvelopeResponse(
                500,
                "Internal Server Error",
                "An unexpected server error occurred",
                List.of(),
                traceId,
                Instant.now()
        );
    }
}
