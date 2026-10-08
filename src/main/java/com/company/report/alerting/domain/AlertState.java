package com.company.report.alerting.domain;

import java.time.Instant;

/**
 * What the evaluator remembers between two evaluations of one rule and scope.
 *
 * @param open           an alert is currently open
 * @param breachStreak   BREACH observations in a row up to now
 * @param okStreak       OK observations in a row up to now
 * @param cooldownUntil  no new alert before this instant; null when there is no cooldown
 * @param lastObservedAt time of the last observation applied; an observation not after it is ignored
 */
public record AlertState(boolean open, int breachStreak, int okStreak, Instant cooldownUntil, Instant lastObservedAt) {

    /** Nothing seen yet for this rule and scope. */
    public static final AlertState INITIAL = new AlertState(false, 0, 0, null, null);

    public AlertState {
        if (breachStreak < 0 || okStreak < 0) {
            throw new IllegalArgumentException("streaks must not be negative");
        }
    }
}
