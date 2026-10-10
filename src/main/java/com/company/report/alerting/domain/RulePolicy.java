package com.company.report.alerting.domain;

import java.time.Duration;
import java.util.Objects;

/**
 * How a rule turns signals into alerts.
 *
 * @param consecutive     BREACH observations in a row needed to fire (one-off noise does not page anyone)
 * @param recovery        OK observations in a row needed to close an open alert (no flapping)
 * @param cooldown        after closing, the same rule and scope does not fire again before this has passed
 * @param absenceIsBreach true for absence rules ("the job did not run"): ABSENT counts as BREACH
 */
public record RulePolicy(int consecutive, int recovery, Duration cooldown, boolean absenceIsBreach) {

    public RulePolicy {
        if (consecutive < 1) {
            throw new IllegalArgumentException("consecutive must be at least 1, was " + consecutive);
        }
        if (recovery < 1) {
            throw new IllegalArgumentException("recovery must be at least 1, was " + recovery);
        }
        Objects.requireNonNull(cooldown, "cooldown must not be null");
        if (cooldown.isNegative()) {
            throw new IllegalArgumentException("cooldown must not be negative, was " + cooldown);
        }
    }
}
