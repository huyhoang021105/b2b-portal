package com.company.report.alerting.domain;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Freshness of one job at one instant, with the signal of each freshness rule.
 *
 * @param expectedDate the latest day that must be built by now (D-1 once the SLA has passed, D-2 before)
 * @param dataAgeHours hours since the end of lastSuccessDate (local time), null if never built
 * @param late         F1: BREACH if late although a run started; ABSENT if nothing started (that is F3)
 * @param failing      F2: BREACH after 2 failed runs in a row
 * @param notRun       F3: ABSENT (an absence rule, so it fires) if no run for D-1 after the start grace
 */
public record JobFreshness(String jobName, Status status, LocalDate expectedDate, LocalDate lastSuccessDate,
                           Instant lastSuccessFinishedAt, Long dataAgeHours, int consecutiveFailures,
                           Signal late, Signal failing, Signal notRun) {

    public enum Status { OK, LATE, FAILING, NOT_RUN }
}
