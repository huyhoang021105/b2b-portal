package com.company.report.shared.adapter.in.dto;

import com.company.report.shared.application.ReportMeta;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/** Envelope of every J1 report response: {@code {"data": ..., "meta": {...}}}. */
public record ReportResponse<T>(@JsonProperty("data") T data, @JsonProperty("meta") Meta meta) {

    public static <T> ReportResponse<T> of(T data, ReportMeta meta) {
        return new ReportResponse<>(data, new Meta(meta.dataAsOf(), meta.generatedAt(), meta.revision(), null));
    }

    /** Same, for a page of a list endpoint; {@code nextCursor} is null on the last page. */
    public static <T> ReportResponse<T> page(T data, ReportMeta meta, String nextCursor) {
        return new ReportResponse<>(data, new Meta(meta.dataAsOf(), meta.generatedAt(), meta.revision(), nextCursor));
    }

    public record Meta(@JsonProperty("data_as_of") Instant dataAsOf,
                       @JsonProperty("generated_at") Instant generatedAt,
                       @JsonProperty("revision") int revision,
                       @JsonProperty("next_cursor") String nextCursor) {
    }
}
