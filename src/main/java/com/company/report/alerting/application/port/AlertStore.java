package com.company.report.alerting.application.port;

import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.Observation;
import com.company.report.alerting.domain.RulePolicy;

import java.time.Instant;
import java.util.List;

/** Alert state and history (ops.alert_state, ops.alert). */
public interface AlertStore {

    /**
     * Records {@code observation} of {@code ruleId}/{@code scopeKey} and judges it with {@code policy}, all in one
     * transaction with the state row locked: two evaluations of the same scope never interleave.
     * <ul>
     *   <li>Newer than the last judged one: one evaluation step. FIRE opens an alert, RESOLVE closes it, a breach
     *       while open counts one more occurrence.</li>
     *   <li>Not newer, with the signal already recorded for that time: ALREADY_SEEN, nothing changes.</li>
     *   <li>Not newer, new or with another signal (correction, late or backfilled day): the stored history is
     *       replayed and the open alert follows it (FIRE, STILL_OPEN, RESOLVE or NONE). A FIRE or RESOLVE
     *       here can be about a past day: callers that notify should say it is a correction. Closed rows are
     *       kept; only the row of an episode the correction reopens goes back to OPEN. A scope judged before
     *       V25 has no stored history and is not replayed (ALREADY_SEEN).</li>
     * </ul>
     * The same time and signal again is ALREADY_SEEN even with another detail: the decision depends on the
     * signal only.
     */
    Decision apply(String ruleId, String scopeKey, String runbook, RulePolicy policy, Observation observation);

    List<OpenAlert> findOpen();

    record OpenAlert(String ruleId, String scopeKey, Instant openedAt, Instant lastSeenAt, int occurrences,
                     String detail, String runbook) {
    }
}
