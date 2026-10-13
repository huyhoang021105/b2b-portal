package com.company.report.requestreport.adapter.in;

import com.company.report.requestreport.domain.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Live raw queries have no committed version ledger yet; unknown watermark/revision remain null. */
public record RequestReportResponse<T>(List<T> data, Meta meta) {
    public static <T> RequestReportResponse<T> of(List<T> rows) {
        return new RequestReportResponse<>(rows, new Meta(null, Instant.now(), null, null));
    }
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Meta(Instant dataAsOf, Instant generatedAt, Long revision, String nextCursor) { }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Hourly(Instant bucketHour, String component, String routeTemplate,
            long totalRequests, long errorCount, BigDecimal errorRatePct,
            @JsonProperty("client_error_4xx") long clientError4xx, @JsonProperty("server_error_5xx") long serverError5xx, long timeoutCount,
            Double p50DurationMs, Double p95DurationMs, Double p99DurationMs) {
        public static Hourly from(RequestHourlyMetric r) {
            return new Hourly(r.bucketHour(), r.component(), r.routeTemplate(), r.totalRequests(), r.errorCount(),
                    r.errorRatePct(), r.clientError4xx(), r.serverError5xx(), r.timeoutCount(),
                    r.p50DurationMs(), r.p95DurationMs(), r.p99DurationMs());
        }
    }
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Error(String component, String routeTemplate, String errorCategory, String errorCode,
            long errorCount, long totalRequests, BigDecimal errorRatePct,
            @JsonProperty("client_error_4xx") long clientError4xx, @JsonProperty("server_error_5xx") long serverError5xx, long timeoutCount) {
        public static Error from(RequestErrorMetric r) {
            return new Error(r.component(), r.routeTemplate(), r.errorCategory(), r.errorCode(), r.errorCount(),
                    r.totalRequests(), r.errorRatePct(), r.clientError4xx(), r.serverError5xx(), r.timeoutCount());
        }
    }
}
