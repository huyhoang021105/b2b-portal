package com.company.report.alerting.domain;

import com.company.report.alerting.domain.Decision.Action;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
 *   <li>A judged observation not after the last one judged is ignored, so evaluating twice is harmless.
 *       A correction of an earlier day goes through {@link #replay} of the whole history instead.</li>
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

    /**
     * Judges a whole history from {@link AlertState#INITIAL}, in time order, with {@link #step}: the state a
     * corrected history leads to, and its last alert episode counted the way the alert store counts it.
     *
     * @throws IllegalArgumentException if two observations have the same time
     */
    public static Replay replay(RulePolicy policy, List<Observation> history) {
        Objects.requireNonNull(policy, "policy must not be null");
        List<Observation> ordered = new ArrayList<>(history);
        ordered.sort(Comparator.comparing(Observation::at));
        AlertState state = AlertState.INITIAL;
        Episode last = null;
        Instant previous = null;
        for (Observation o : ordered) {
            if (o.at().equals(previous)) {
                throw new IllegalArgumentException("two observations at " + o.at());
            }
            previous = o.at();
            Decision decision = step(policy, state, o.at(), o.signal());
            boolean breach = decision.next().breachStreak() > state.breachStreak();
            last = switch (decision.action()) {
                case FIRE -> new Episode(o.at(), o.at(), 1, o.detail(), null);
                // An unjudged day (LOW_SAMPLE, ABSENT) leaves the state as it was: the store does not touch the alert.
                case STILL_OPEN -> decision.next().equals(state) ? last : last.seen(o.at(), breach, o.detail());
                case RESOLVE -> new Episode(last.openedAt(), o.at(), last.occurrences(), last.detail(), o.at());
                case NONE, ALREADY_SEEN -> last;
            };
            state = decision.next();
        }
        return new Replay(state, last);
    }

    /** Where a replayed history ends. @param last the latest alert episode, null if the history never fired */
    public record Replay(AlertState state, Episode last) {
    }

    /** One alert from firing to resolving. @param resolvedAt null while still open */
    public record Episode(Instant openedAt, Instant lastSeenAt, int occurrences, String detail, Instant resolvedAt) {

        // Same rule as the store: only a breach counts and replaces the detail; an OK day only moves last seen.
        Episode seen(Instant at, boolean breach, String breachDetail) {
            return breach ? new Episode(openedAt, at, occurrences + 1, breachDetail, null)
                    : new Episode(openedAt, at, occurrences, detail, null);
        }
    }

    // State unchanged, lastObservedAt included: the same observation can still be judged later.
    private static Decision noJudgement(AlertState state) {
        return new Decision(state.open() ? Action.STILL_OPEN : Action.NONE, state);
    }
}
