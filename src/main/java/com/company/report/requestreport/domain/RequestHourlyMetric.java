package com.company.report.requestreport.domain;

import java.math.BigDecimal;
import java.time.Instant;

/** Percentiles retain interpolation fractions; rates are percentages, durations are milliseconds. */
public record RequestHourlyMetric(Instant bucketHour, String component, String routeTemplate,
        long totalRequests, long errorCount, BigDecimal errorRatePct,
        long clientError4xx, long serverError5xx, long timeoutCount,
        Double p50DurationMs, Double p95DurationMs, Double p99DurationMs) {
}
