package com.company.report.errorcase.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record RequestHourlyRollup(
        Instant bucketHour,
        String component,
        String routeTemplate,
        String errorCategory,
        int totalRequests,
        int errorCount,
        BigDecimal errorRate,
        int clientError4xx,
        int serverError5xx,
        int timeoutCount,
        Integer p50DurationMs,
        Integer p95DurationMs,
        Integer p99DurationMs
) {
}
