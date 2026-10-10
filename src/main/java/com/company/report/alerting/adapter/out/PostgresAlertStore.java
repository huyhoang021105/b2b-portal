package com.company.report.alerting.adapter.out;

import com.company.report.alerting.application.port.AlertStore;
import com.company.report.alerting.domain.AlertState;
import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.Decision.Action;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/** {@link AlertStore} on ops.alert_state and ops.alert (V22). Bound parameters only. */
public class PostgresAlertStore implements AlertStore {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public PostgresAlertStore(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(
                Objects.requireNonNull(jdbc.getDataSource(), "jdbc has no DataSource")));
    }

    @Override
    public Decision apply(String ruleId, String scopeKey, String runbook, String detail,
                          Function<AlertState, Decision> step) {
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
            Decision decision = step.apply(before);
            if (decision.action() == Action.ALREADY_SEEN) {
                return decision;
            }
            AlertState after = decision.next();
            jdbc.update("""
                    UPDATE ops.alert_state
                    SET is_open = ?, breach_streak = ?, ok_streak = ?, cooldown_until = ?, last_observed_at = ?,
                        updated_at = now()
                    WHERE rule_id = ? AND scope_key = ?
                    """, after.open(), after.breachStreak(), after.okStreak(), timestamp(after.cooldownUntil()),
                    timestamp(after.lastObservedAt()), ruleId, scopeKey);
            Timestamp at = timestamp(after.lastObservedAt());
            switch (decision.action()) {
                case FIRE -> jdbc.update("""
                        INSERT INTO ops.alert (id, rule_id, scope_key, status, opened_at, last_seen_at, occurrences,
                                               detail, runbook)
                        VALUES (?, ?, ?, 'OPEN', ?, ?, 1, ?, ?)
                        """, UUID.randomUUID(), ruleId, scopeKey, at, at, detail, runbook);
                case STILL_OPEN -> {
                    // Only a breach updates the detail: an OK day while recovering must not hide the breach value.
                    boolean breach = after.breachStreak() > before.breachStreak();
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
            return decision;
        });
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
