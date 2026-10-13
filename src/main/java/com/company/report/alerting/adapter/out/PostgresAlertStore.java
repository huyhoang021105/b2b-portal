package com.company.report.alerting.adapter.out;

import com.company.report.alerting.application.port.AlertStore;
import com.company.report.alerting.domain.AlertState;
import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.Decision.Action;
import com.company.report.alerting.domain.Observation;
import com.company.report.alerting.domain.RuleEvaluator;
import com.company.report.alerting.domain.RulePolicy;
import com.company.report.alerting.domain.Signal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** {@link AlertStore} on ops.alert_state, ops.alert (V22) and ops.alert_observation (V25). Bound parameters only. */
public class PostgresAlertStore implements AlertStore {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public PostgresAlertStore(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(
                Objects.requireNonNull(jdbc.getDataSource(), "jdbc has no DataSource")));
    }

    @Override
    public Decision apply(String ruleId, String scopeKey, String runbook, RulePolicy policy, Observation observation) {
        return transaction.execute(status -> {
            jdbc.update("""
                    INSERT INTO ops.alert_state (rule_id, scope_key, is_open, breach_streak, ok_streak)
                    VALUES (?, ?, false, 0, 0)
                    ON CONFLICT (rule_id, scope_key) DO NOTHING
                    """, ruleId, scopeKey);
            // FOR UPDATE: a second evaluation of the same scope waits here, then sees ALREADY_SEEN.
            AlertState before = jdbc.queryForObject("""
                    SELECT is_open, breach_streak, ok_streak, cooldown_until, last_observed_at
                    FROM ops.alert_state WHERE rule_id = ? AND scope_key = ? FOR UPDATE
                    """, (rs, i) -> new AlertState(rs.getBoolean(1), rs.getInt(2), rs.getInt(3),
                    instant(rs.getTimestamp(4)), instant(rs.getTimestamp(5))), ruleId, scopeKey);
            Instant at = observation.at();
            boolean newest = before.lastObservedAt() == null || at.isAfter(before.lastObservedAt());
            List<String> recorded = jdbc.queryForList("""
                    SELECT signal FROM ops.alert_observation WHERE rule_id = ? AND scope_key = ? AND observed_at = ?
                    """, String.class, ruleId, scopeKey, timestamp(at));
            if (!newest && recorded.contains(observation.signal().name())) {
                return new Decision(Action.ALREADY_SEEN, before);
            }
            jdbc.update("""
                    INSERT INTO ops.alert_observation (rule_id, scope_key, observed_at, signal, detail)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (rule_id, scope_key, observed_at)
                    DO UPDATE SET signal = EXCLUDED.signal, detail = EXCLUDED.detail, recorded_at = now()
                    """, ruleId, scopeKey, timestamp(at), observation.signal().name(), observation.detail());
            if (!newest) {
                return correct(ruleId, scopeKey, runbook, policy, before, at);
            }
            Decision decision = RuleEvaluator.step(policy, before, at, observation.signal());
            saveState(ruleId, scopeKey, decision.next());
            applyStep(ruleId, scopeKey, runbook, before, decision, observation.detail());
            return decision;
        });
    }

    private void applyStep(String ruleId, String scopeKey, String runbook, AlertState before, Decision decision,
                           String detail) {
        Timestamp at = timestamp(decision.next().lastObservedAt());
        switch (decision.action()) {
            case FIRE -> jdbc.update("""
                    INSERT INTO ops.alert (id, rule_id, scope_key, status, opened_at, last_seen_at, occurrences,
                                           detail, runbook)
                    VALUES (?, ?, ?, 'OPEN', ?, ?, 1, ?, ?)
                    """, UUID.randomUUID(), ruleId, scopeKey, at, at, detail, runbook);
            case STILL_OPEN -> {
                // Only a breach updates the detail: an OK day while recovering must not hide the breach value.
                boolean breach = decision.next().breachStreak() > before.breachStreak();
                jdbc.update("""
                        UPDATE ops.alert
                        SET last_seen_at = ?, occurrences = occurrences + ?, detail = COALESCE(?, detail)
                        WHERE rule_id = ? AND scope_key = ? AND status = 'OPEN'
                        """, at, breach ? 1 : 0, breach ? detail : null, ruleId, scopeKey);
            }
            case RESOLVE -> jdbc.update("""
                    UPDATE ops.alert SET status = 'RESOLVED', resolved_at = ?, last_seen_at = ?
                    WHERE rule_id = ? AND scope_key = ? AND status = 'OPEN'
                    """, at, at, ruleId, scopeKey);
            default -> {
                // NONE: only the state changed
            }
        }
    }

    // A correction: judge the whole stored history again and make the open alert follow it.
    private Decision correct(String ruleId, String scopeKey, String runbook, RulePolicy policy, AlertState before,
                             Instant correctedAt) {
        Boolean replayable = jdbc.queryForObject(
                "SELECT replayable FROM ops.alert_state WHERE rule_id = ? AND scope_key = ?",
                Boolean.class, ruleId, scopeKey);
        if (!Boolean.TRUE.equals(replayable)) {
            return new Decision(Action.ALREADY_SEEN, before);   // judged before V25: no history to replay
        }
        List<Observation> history = jdbc.query("""
                SELECT observed_at, signal, detail FROM ops.alert_observation
                WHERE rule_id = ? AND scope_key = ? ORDER BY observed_at
                """, (rs, i) -> new Observation(instant(rs.getTimestamp(1)), Signal.valueOf(rs.getString(2)),
                rs.getString(3)), ruleId, scopeKey);
        RuleEvaluator.Replay replay = RuleEvaluator.replay(policy, history);
        RuleEvaluator.Episode episode = replay.last();
        // State from before V25 has no stored history: never move the de-duplication mark backwards.
        AlertState after = withLastObserved(replay.state(), before.lastObservedAt());
        boolean openRow = !jdbc.queryForList("""
                SELECT id FROM ops.alert WHERE rule_id = ? AND scope_key = ? AND status = 'OPEN'
                """, UUID.class, ruleId, scopeKey).isEmpty();
        Action action;
        if (after.open() && openRow) {
            jdbc.update("""
                    UPDATE ops.alert SET opened_at = ?, last_seen_at = ?, occurrences = ?, detail = ?
                    WHERE rule_id = ? AND scope_key = ? AND status = 'OPEN'
                    """, timestamp(episode.openedAt()), timestamp(episode.lastSeenAt()), episode.occurrences(),
                    episode.detail(), ruleId, scopeKey);
            action = Action.STILL_OPEN;
        } else if (after.open() && reopen(ruleId, scopeKey, episode)) {
            action = Action.FIRE;
        } else if (after.open()) {
            jdbc.update("""
                    INSERT INTO ops.alert (id, rule_id, scope_key, status, opened_at, last_seen_at, occurrences,
                                           detail, runbook)
                    VALUES (?, ?, ?, 'OPEN', ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), ruleId, scopeKey, timestamp(episode.openedAt()),
                    timestamp(episode.lastSeenAt()), episode.occurrences(), episode.detail(), runbook);
            action = Action.FIRE;
        } else if (openRow) {
            Instant resolvedAt = episode != null && episode.resolvedAt() != null ? episode.resolvedAt() : correctedAt;
            jdbc.update("""
                    UPDATE ops.alert
                    SET status = 'RESOLVED', resolved_at = GREATEST(opened_at, ?),
                        last_seen_at = GREATEST(last_seen_at, ?),
                        detail = COALESCE(detail || ' | ', '') || 'resolved by correction'
                    WHERE rule_id = ? AND scope_key = ? AND status = 'OPEN'
                    """, timestamp(resolvedAt), timestamp(resolvedAt), ruleId, scopeKey);
            action = Action.RESOLVE;
        } else {
            action = Action.NONE;
        }
        saveState(ruleId, scopeKey, after);
        return new Decision(action, after);
    }

    // The corrected history says the episode closed too early: reopen its row instead of adding a duplicate.
    private boolean reopen(String ruleId, String scopeKey, RuleEvaluator.Episode episode) {
        return jdbc.update("""
                UPDATE ops.alert SET status = 'OPEN', resolved_at = NULL, last_seen_at = ?, occurrences = ?, detail = ?
                WHERE id = (SELECT id FROM ops.alert
                            WHERE rule_id = ? AND scope_key = ? AND status = 'RESOLVED' AND opened_at = ?
                            ORDER BY resolved_at DESC LIMIT 1)
                """, timestamp(episode.lastSeenAt()), episode.occurrences(), episode.detail(), ruleId, scopeKey,
                timestamp(episode.openedAt())) == 1;
    }

    private void saveState(String ruleId, String scopeKey, AlertState after) {
        jdbc.update("""
                UPDATE ops.alert_state
                SET is_open = ?, breach_streak = ?, ok_streak = ?, cooldown_until = ?, last_observed_at = ?,
                    updated_at = now()
                WHERE rule_id = ? AND scope_key = ?
                """, after.open(), after.breachStreak(), after.okStreak(), timestamp(after.cooldownUntil()),
                timestamp(after.lastObservedAt()), ruleId, scopeKey);
    }

    private static AlertState withLastObserved(AlertState state, Instant floor) {
        if (floor == null || (state.lastObservedAt() != null && !state.lastObservedAt().isBefore(floor))) {
            return state;
        }
        return new AlertState(state.open(), state.breachStreak(), state.okStreak(), state.cooldownUntil(), floor);
    }

    @Override
    public List<OpenAlert> findOpen() {
        return jdbc.query("""
                SELECT rule_id, scope_key, opened_at, last_seen_at, occurrences, detail, runbook
                FROM ops.alert WHERE status = 'OPEN' ORDER BY opened_at, rule_id, scope_key
                """, (rs, i) -> new OpenAlert(rs.getString(1), rs.getString(2), instant(rs.getTimestamp(3)),
                instant(rs.getTimestamp(4)), rs.getInt(5), rs.getString(6), rs.getString(7)));
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static Timestamp timestamp(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }
}
