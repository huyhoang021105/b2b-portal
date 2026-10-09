package com.company.report.integration;

import com.company.report.alerting.adapter.out.PostgresAlertStore;
import com.company.report.alerting.application.usecase.AlertService;
import com.company.report.alerting.domain.AlertRule;
import com.company.report.alerting.domain.Decision.Action;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.company.report.alerting.domain.Signal.BREACH;
import static com.company.report.alerting.domain.Signal.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * ops.alert_state / ops.alert on PostgreSQL (V22): de-duplication, recovery, cooldown and two evaluations of
 * the same scope at once. Rule D1 (fires after 2 breaches, closes after 2 OKs, 2 days cooldown). Every test
 * uses its own scope key, so they do not depend on run order.
 */
@Testcontainers
class AlertStoreIntegrationTest {

    private static final AlertRule RULE = AlertRule.D1_UNASSIGNED_SPIKE;
    private static final Instant DAY_0 = Instant.parse("2026-10-01T17:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static AlertService alerts;

    @BeforeAll
    static void migrate() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        alerts = new AlertService(new PostgresAlertStore(jdbc));
    }

    @Test
    @DisplayName("fires once after 2 breaches; a longer breach adds occurrences, not alerts")
    void firesOnceAndCountsOccurrences() {
        String scope = "vn.dedup";
        assertEquals(Action.NONE, alerts.record(RULE, scope, day(0), BREACH, "+6").action());
        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(1), BREACH, "+6").action());
        assertEquals(Action.STILL_OPEN, alerts.record(RULE, scope, day(2), BREACH, "+8").action());

        assertEquals(1, alertRows(scope));
        assertEquals("OPEN|2|+8", jdbc.queryForObject(
                "SELECT status || '|' || occurrences || '|' || detail FROM ops.alert WHERE scope_key = ?",
                String.class, scope));
    }

    @Test
    @DisplayName("an OK day while the alert stays open does not overwrite the breach detail")
    void okDayKeepsBreachDetail() {
        String scope = "vn.detail";
        alerts.record(RULE, scope, day(0), BREACH, "unassigned_over_7d=40");
        alerts.record(RULE, scope, day(1), BREACH, "unassigned_over_7d=40");
        assertEquals(Action.STILL_OPEN, alerts.record(RULE, scope, day(2), OK, "unassigned_over_7d=5").action());

        assertEquals("unassigned_over_7d=40", jdbc.queryForObject(
                "SELECT detail FROM ops.alert WHERE scope_key = ? AND status = 'OPEN'", String.class, scope));
    }

    @Test
    @DisplayName("evaluating the same day twice changes nothing (scheduler re-runs are harmless)")
    void sameObservationTwice() {
        String scope = "vn.replay";
        alerts.record(RULE, scope, day(0), BREACH, null);

        assertEquals(Action.ALREADY_SEEN, alerts.record(RULE, scope, day(0), BREACH, null).action());
        assertEquals(1, jdbc.queryForObject(
                "SELECT breach_streak FROM ops.alert_state WHERE scope_key = ?", Integer.class, scope));
        assertEquals(0, alertRows(scope));
    }

    @Test
    @DisplayName("closes after 2 OKs; during the cooldown it does not reopen; after it, a new alert row is opened")
    void recoveryAndCooldown() {
        String scope = "vn.cooldown";
        alerts.record(RULE, scope, day(0), BREACH, null);
        alerts.record(RULE, scope, day(1), BREACH, null);
        alerts.record(RULE, scope, day(2), OK, null);
        assertEquals(Action.RESOLVE, alerts.record(RULE, scope, day(3), OK, null).action());

        assertEquals(Action.NONE, alerts.record(RULE, scope, day(4), BREACH, null).action());
        assertEquals(Action.NONE, alerts.record(RULE, scope, day(4).plusSeconds(3600), BREACH, null).action(),
                "2 breaches but still cooling down until day 5");
        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(5), BREACH, null).action());

        assertEquals(List.of("RESOLVED", "OPEN"), jdbc.queryForList(
                "SELECT status FROM ops.alert WHERE scope_key = ? ORDER BY opened_at", String.class, scope));
        assertEquals(1, alerts.openAlerts().stream().filter(a -> a.scopeKey().equals(scope)).count());
    }

    @Test
    @DisplayName("two evaluations of the same observation at once: exactly one alert")
    void concurrentEvaluations() throws Exception {
        String scope = "vn.concurrent";
        alerts.record(RULE, scope, day(0), BREACH, null);

        CountDownLatch start = new CountDownLatch(1);
        Callable<Action> evaluate = () -> {
            start.await();
            return alerts.record(RULE, scope, day(1), BREACH, null).action();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Action>> results = new ArrayList<>(List.of(pool.submit(evaluate), pool.submit(evaluate)));
            start.countDown();
            List<Action> actions = new ArrayList<>();
            for (Future<Action> f : results) {
                actions.add(f.get());
            }
            actions.sort(null);
            assertEquals(List.of(Action.FIRE, Action.ALREADY_SEEN), actions);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, alertRows(scope));
    }

    @Test
    @DisplayName("the database itself refuses a second open alert for the same rule and scope")
    void uniqueOpenAlertInDatabase() {
        String scope = "vn.unique";
        insertOpenAlert(scope);

        assertThrows(DataIntegrityViolationException.class, () -> insertOpenAlert(scope));
    }

    private static void insertOpenAlert(String scope) {
        jdbc.update("""
                INSERT INTO ops.alert (id, rule_id, scope_key, status, opened_at, last_seen_at, occurrences, runbook)
                VALUES (?, ?, ?, 'OPEN', now(), now(), 1, ?)
                """, UUID.randomUUID(), RULE.name(), scope, RULE.runbook());
    }

    private static int alertRows(String scope) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE scope_key = ?", Integer.class, scope);
        return n == null ? 0 : n;
    }

    private static Instant day(int n) {
        return DAY_0.plus(Duration.ofDays(n));
    }
}
