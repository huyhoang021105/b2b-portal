package com.company.report.unit;

import com.company.report.alerting.domain.AlertState;
import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.Decision.Action;
import com.company.report.alerting.domain.RuleEvaluator;
import com.company.report.alerting.domain.RulePolicy;
import com.company.report.alerting.domain.Signal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.company.report.alerting.domain.Signal.ABSENT;
import static com.company.report.alerting.domain.Signal.BREACH;
import static com.company.report.alerting.domain.Signal.LOW_SAMPLE;
import static com.company.report.alerting.domain.Signal.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RuleEvaluatorTest {

    private static final Instant T0 = Instant.parse("2026-10-01T00:00:00Z");
    private static final Duration STEP = Duration.ofDays(1);
    /** Fires after 2 breaches, closes after 2 OKs, then 3 days of cooldown. */
    private static final RulePolicy POLICY = new RulePolicy(2, 2, Duration.ofDays(3), false);

    @Test
    @DisplayName("consecutive: one breach does not fire, the second in a row does")
    void firesAfterConsecutiveBreaches() {
        assertEquals(List.of(Action.NONE, Action.FIRE), actions(POLICY, BREACH, BREACH));
    }

    @Test
    @DisplayName("consecutive: an OK in between restarts the streak (one-day noise never fires)")
    void okBreaksTheStreak() {
        assertEquals(List.of(Action.NONE, Action.NONE, Action.NONE, Action.FIRE),
                actions(POLICY, BREACH, OK, BREACH, BREACH));
    }

    @Test
    @DisplayName("an open alert is not fired again while the breach goes on (no duplicate)")
    void openAlertDoesNotFireTwice() {
        assertEquals(List.of(Action.NONE, Action.FIRE, Action.STILL_OPEN, Action.STILL_OPEN),
                actions(POLICY, BREACH, BREACH, BREACH, BREACH));
    }

    @Test
    @DisplayName("recovery: one OK keeps the alert open, the second closes it and starts the cooldown")
    void resolvesAfterRecoveryOks() {
        List<Decision> steps = run(POLICY, BREACH, BREACH, OK, OK);

        assertEquals(List.of(Action.NONE, Action.FIRE, Action.STILL_OPEN, Action.RESOLVE), actionsOf(steps));
        AlertState closed = steps.get(3).next();
        assertEquals(false, closed.open());
        assertEquals(at(3).plus(Duration.ofDays(3)), closed.cooldownUntil());
    }

    @Test
    @DisplayName("cooldown: a breach right after closing does not fire; once the cooldown ends it does")
    void cooldownDelaysTheNextAlert() {
        // fire on day 1, close on day 3 (cooldown until day 6), breach again from day 4
        List<Action> actions = actions(POLICY, BREACH, BREACH, OK, OK, BREACH, BREACH, BREACH);

        assertEquals(List.of(Action.NONE, Action.FIRE, Action.STILL_OPEN, Action.RESOLVE,
                Action.NONE, Action.NONE, Action.FIRE), actions);
    }

    @Test
    @DisplayName("min_sample: LOW_SAMPLE neither fires, nor breaks the streak, nor closes an open alert")
    void lowSampleIsNoJudgement() {
        assertEquals(List.of(Action.NONE, Action.NONE, Action.FIRE), actions(POLICY, BREACH, LOW_SAMPLE, BREACH));
        assertEquals(List.of(Action.NONE, Action.FIRE, Action.STILL_OPEN, Action.STILL_OPEN, Action.STILL_OPEN),
                actions(POLICY, BREACH, BREACH, OK, LOW_SAMPLE, LOW_SAMPLE));
    }

    @Test
    @DisplayName("absence: ABSENT is no judgement for a normal rule but a breach for an absence rule")
    void absence() {
        RulePolicy absenceRule = new RulePolicy(1, 1, Duration.ZERO, true);

        assertEquals(List.of(Action.NONE, Action.NONE), actions(POLICY, ABSENT, ABSENT));
        assertEquals(List.of(Action.FIRE, Action.STILL_OPEN, Action.RESOLVE), actions(absenceRule, ABSENT, ABSENT, OK));
    }

    @Test
    @DisplayName("no judgement does not use up the observation: the same day is judged once its data arrives")
    void noJudgementCanBeRetried() {
        RulePolicy fireAtOnce = new RulePolicy(1, 1, Duration.ZERO, false);
        Decision notYet = RuleEvaluator.step(fireAtOnce, AlertState.INITIAL, T0, ABSENT);   // telemetry not built

        Decision judged = RuleEvaluator.step(fireAtOnce, notYet.next(), T0, BREACH);        // built, totals differ

        assertEquals(Action.NONE, notYet.action());
        assertEquals(Action.FIRE, judged.action());
    }

    @Test
    @DisplayName("evaluating the same observation twice changes nothing (ALREADY_SEEN)")
    void sameObservationIsIgnored() {
        Decision first = RuleEvaluator.step(POLICY, AlertState.INITIAL, T0, BREACH);

        Decision again = RuleEvaluator.step(POLICY, first.next(), T0, BREACH);
        Decision older = RuleEvaluator.step(POLICY, first.next(), T0.minusSeconds(1), BREACH);

        assertEquals(Action.ALREADY_SEEN, again.action());
        assertSame(first.next(), again.next());
        assertEquals(Action.ALREADY_SEEN, older.action());
        assertEquals(1, again.next().breachStreak(), "the replay did not count as a second breach");
    }

    @Test
    @DisplayName("a policy with consecutive or recovery below 1, or a negative cooldown, is rejected")
    void invalidPolicy() {
        assertThrows(IllegalArgumentException.class, () -> new RulePolicy(0, 1, Duration.ZERO, false));
        assertThrows(IllegalArgumentException.class, () -> new RulePolicy(1, 0, Duration.ZERO, false));
        assertThrows(IllegalArgumentException.class, () -> new RulePolicy(1, 1, Duration.ofSeconds(-1), false));
    }

    /** Applies the signals one day apart, starting from the initial state. */
    private static List<Decision> run(RulePolicy policy, Signal... signals) {
        List<Decision> steps = new ArrayList<>();
        AlertState state = AlertState.INITIAL;
        for (int i = 0; i < signals.length; i++) {
            Decision d = RuleEvaluator.step(policy, state, at(i), signals[i]);
            steps.add(d);
            state = d.next();
        }
        return steps;
    }

    private static List<Action> actions(RulePolicy policy, Signal... signals) {
        return actionsOf(run(policy, signals));
    }

    private static List<Action> actionsOf(List<Decision> steps) {
        return steps.stream().map(Decision::action).toList();
    }

    private static Instant at(int day) {
        return T0.plus(STEP.multipliedBy(day));
    }
}
