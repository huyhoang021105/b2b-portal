package com.company.report.alerting.application.port;

import com.company.report.alerting.domain.AlertState;
import com.company.report.alerting.domain.Decision;

import java.time.Instant;
import java.util.List;
import java.util.function.Function;

/** Alert state and history (ops.alert_state, ops.alert). */
public interface AlertStore {

    /**
     * Reads the state of {@code ruleId}/{@code scopeKey}, applies {@code step} and stores the result, all in one
     * transaction with the state row locked: two evaluations of the same scope never interleave.
     * FIRE opens an alert, RESOLVE closes it, a breach while open counts one more occurrence.
     */
    Decision apply(String ruleId, String scopeKey, String runbook, String detail, Function<AlertState, Decision> step);

    List<OpenAlert> findOpen();

    record OpenAlert(String ruleId, String scopeKey, Instant openedAt, Instant lastSeenAt, int occurrences,
                     String detail, String runbook) {
    }
}
