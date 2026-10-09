package com.company.report.alerting.domain;

import com.company.report.alerting.domain.Decision.Action;

import java.time.Instant;
import java.util.Objects;

/**
 * State machine of one rule for one scope (min_sample, consecutive, cooldown, recovery, absence).
 * A pure function: the same policy, state and signal always give the same decision, so production and the
 * incidents.yaml replay run exactly this code.
 * <ul>
 *   <li>BREACH: the breach streak grows; at {@code consecutive} the alert fires, unless cooling down.</li>
 *   <li>OK: the OK streak grows; at {@code recovery} an open alert closes and the cooldown starts.</li>
 *   <li>LOW_SAMPLE, and ABSENT outside absence rules: no judgement. Streaks are kept, nothing fires or
 *       closes: missing or tiny data must not page anyone, and must not close a real incident either. The
 *       observation is not used up: once its data arrives (e.g. telemetry built later) it is judged.</li>
 *   <li>A judged observation not after the last one judged is ignored, so evaluating twice is harmless.</li>
 * </ul>
 */
public final class RuleEvaluator {

    private RuleEvaluator() {
    }

    public static Decision step(RulePolicy policy, AlertState state, Instant at, Signal signal) {
        Objects.requireNonNull(policy, "policy must not be null");
        Objects.requireNonNull(state, "state must not be null");
        Objects.requireNonNull(at, "at must not be null");
        Objects.requireNonNull(signal, "signal must not be null");
        if (state.lastObservedAt() != null && !at.isAfter(state.lastObservedAt())) {
            return new Decision(Action.ALREADY_SEEN, state);
        }
        Signal effective = signal == Signal.ABSENT && policy.absenceIsBreach() ? Signal.BREACH : signal;
        return switch (effective) {
            case BREACH -> onBreach(policy, state, at);
            case OK -> onOk(policy, state, at);
            case LOW_SAMPLE, ABSENT -> noJudgement(state);
        };
    }

    private static Decision onBreach(RulePolicy policy, AlertState state, Instant at) {
        int streak = state.breachStreak() + 1;
        if (state.open()) {
            return new Decision(Action.STILL_OPEN, new AlertState(true, streak, 0, state.cooldownUntil(), at));
        }
        boolean coolingDown = state.cooldownUntil() != null && at.isBefore(state.cooldownUntil());
        if (streak >= policy.consecutive() && !coolingDown) {
            return new Decision(Action.FIRE, new AlertState(true, streak, 0, null, at));
        }
        return new Decision(Action.NONE, new AlertState(false, streak, 0, state.cooldownUntil(), at));
    }

    private static Decision onOk(RulePolicy policy, AlertState state, Instant at) {
        int streak = state.okStreak() + 1;
        if (state.open() && streak >= policy.recovery()) {
            return new Decision(Action.RESOLVE, new AlertState(false, 0, streak, at.plus(policy.cooldown()), at));
        }
        Action action = state.open() ? Action.STILL_OPEN : Action.NONE;
        return new Decision(action, new AlertState(state.open(), 0, streak, state.cooldownUntil(), at));
    }

    // State unchanged, lastObservedAt included: the same observation can still be judged later.
    private static Decision noJudgement(AlertState state) {
        return new Decision(state.open() ? Action.STILL_OPEN : Action.NONE, state);
    }
}
