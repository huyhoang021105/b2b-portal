package com.company.report.requestreport.domain;

import java.math.BigDecimal;

/** totalRequests is the same component/route's denominator over the entire filtered interval. */
public record RequestErrorMetric(String component, String routeTemplate, String errorCategory, String errorCode,
        long errorCount, long totalRequests, BigDecimal errorRatePct,
        long clientError4xx, long serverError5xx, long timeoutCount) {
}
