package com.company.report.unit;

import com.company.report.alerting.domain.AlertState;
import com.company.report.alerting.domain.Observation;
import com.company.report.alerting.domain.RuleEvaluator;
import com.company.report.alerting.domain.RulePolicy;
import com.company.report.alerting.domain.Signal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.company.report.alerting.domain.Signal.BREACH;
import static com.company.report.alerting.domain.Signal.LOW_SAMPLE;
import static com.company.report.alerting.domain.Signal.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Replaying a rule's whole history: the basis for corrections of an already judged day. */
class RuleReplayTest {

    private static final Instant T0 = Instant.parse("2026-10-01T00:00:00Z");
    /** Fires after 2 breaches, closes after 2 OKs, then 3 days of cooldown. */
    private static final RulePolicy POLICY = new RulePolicy(2, 2, Duration.ofDays(3), false);

    private static Instant day(int n) {
        return T0.plus(Duration.ofDays(n));
    }

    private static List<Observation> history(Signal... signals) {
        List<Observation> observations = new ArrayList<>();
        for (int i = 0; i < signals.length; i++) {
            observations.add(new Observation(day(i), signals[i], "d" + i));
        }
        return observations;
    }

    @Test
    @DisplayName("replay ends in the same state as judging the observations one by one")
    void sameAsStepByStep() {
        List<Observation> history = history(BREACH, OK, BREACH, BREACH, BREACH, LOW_SAMPLE, OK, OK, BREACH);
        AlertState state = AlertState.INITIAL;
        for (Observation o : history) {
            state = RuleEvaluator.step(POLICY, state, o.at(), o.signal()).next();
        }

        assertEquals(state, RuleEvaluator.replay(POLICY, history).state());
    }

    @Test
    @DisplayName("BREACH↔OK: an ongoing breach is one open episode from the firing day, counting breaches")
    void openEpisode() {
        RuleEvaluator.Replay replay = RuleEvaluator.replay(POLICY, history(OK, BREACH, BREACH, BREACH));

        assertTrue(replay.state().open());
        assertEquals(new RuleEvaluator.Episode(day(2), day(3), 2, "d3", null), replay.last());
    }

    @Test
    @DisplayName("recovery: two OKs close the episode on the second, and the cooldown starts there")
    void recoveredEpisode() {
        RuleEvaluator.Replay replay = RuleEvaluator.replay(POLICY, history(BREACH, BREACH, OK, OK));

        assertFalse(replay.state().open());
        assertEquals(day(3), replay.last().resolvedAt());
        assertEquals(day(3).plus(Duration.ofDays(3)), replay.state().cooldownUntil());
    }

    @Test
    @DisplayName("cooldown holds in replay too: breaches right after closing do not open a second episode")
    void cooldownInReplay() {
        RuleEvaluator.Replay replay = RuleEvaluator.replay(POLICY, history(BREACH, BREACH, OK, OK, BREACH, BREACH));

        assertFalse(replay.state().open());
        assertEquals(day(1), replay.last().openedAt(), "still the first episode");
    }

    @Test
    @DisplayName("an unjudged day while open (LOW_SAMPLE) does not move last seen, as in the live store")
    void unjudgedDayKeepsLastSeen() {
        RuleEvaluator.Replay replay = RuleEvaluator.replay(POLICY, history(BREACH, BREACH, LOW_SAMPLE));

        assertEquals(new RuleEvaluator.Episode(day(1), day(1), 1, "d1", null), replay.last());
    }

    @Test
    @DisplayName("observation times are kept to the microsecond, like the database stores them")
    void microsecondTimes() {
        assertEquals(T0.plusNanos(1_000), new Observation(T0.plusNanos(1_999), OK, null).at());
    }

    @Test
    @DisplayName("a history that never fires has no episode")
    void noEpisode() {
        assertNull(RuleEvaluator.replay(POLICY, history(BREACH, OK, LOW_SAMPLE, BREACH)).last());
        assertEquals(AlertState.INITIAL, RuleEvaluator.replay(POLICY, List.of()).state());
    }

    @Test
    @DisplayName("observations are replayed in time order; two at the same time are refused")
    void ordering() {
        List<Observation> shuffled = new ArrayList<>(history(BREACH, BREACH, OK));
        Collections.reverse(shuffled);

        assertEquals(RuleEvaluator.replay(POLICY, history(BREACH, BREACH, OK)),
                RuleEvaluator.replay(POLICY, shuffled));
        assertThrows(IllegalArgumentException.class, () -> RuleEvaluator.replay(POLICY,
                List.of(new Observation(T0, OK, null), new Observation(T0, BREACH, null))));
    }
}
