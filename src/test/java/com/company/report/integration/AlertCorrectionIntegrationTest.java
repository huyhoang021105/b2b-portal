package com.company.report.integration;

import com.company.report.alerting.adapter.out.PostgresAlertStore;
import com.company.report.alerting.application.usecase.AlertService;
import com.company.report.alerting.domain.AlertRule;
import com.company.report.alerting.domain.Decision.Action;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static com.company.report.alerting.domain.Signal.BREACH;
import static com.company.report.alerting.domain.Signal.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A day already judged is corrected (rebuilt or backfilled with other numbers): the rule's history is replayed
 * and the open alert follows the corrected data. Rule D1: fires after 2 breaches, closes after 2 OKs.
 * Every test uses its own scope key.
 */
@Testcontainers
class AlertCorrectionIntegrationTest {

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

    private static Instant day(int n) {
        return DAY_0.plus(Duration.ofDays(n));
    }

    @Test
    @DisplayName("correction opens: two days corrected to BREACH fire the alert from the second corrected day")
    void correctionOpens() {
        String scope = "vn.corr_open";
        for (int d = 0; d < 3; d++) {
            alerts.record(RULE, scope, day(d), OK, "ok");
        }

        assertEquals(Action.NONE, alerts.record(RULE, scope, day(1), BREACH, "+6").action());
        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(2), BREACH, "+7").action());

        assertEquals("OPEN|1|+7", alert(scope, "status || '|' || occurrences || '|' || detail"));
        assertEquals(Timestamp.from(day(2)), jdbc.queryForObject(
                "SELECT opened_at FROM ops.alert WHERE scope_key = ?", Timestamp.class, scope));
    }

    @Test
    @DisplayName("correction closes: a breach day corrected to OK resolves the alert; its row stays as history")
    void correctionCloses() {
        String scope = "vn.corr_close";
        alerts.record(RULE, scope, day(0), BREACH, "+6");
        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(1), BREACH, "+6").action());
        alerts.record(RULE, scope, day(2), BREACH, "+6");

        assertEquals(Action.RESOLVE, alerts.record(RULE, scope, day(1), OK, "ok").action());

        assertEquals(1, alertRows(scope));
        String row = alert(scope, "status || '|' || detail");
        assertTrue(row.startsWith("RESOLVED|") && row.contains("correction"), row);
    }

    @Test
    @DisplayName("the same correction twice changes nothing the second time")
    void sameCorrectionTwice() {
        String scope = "vn.corr_twice";
        alerts.record(RULE, scope, day(0), OK, "ok");
        alerts.record(RULE, scope, day(1), OK, "ok");

        alerts.record(RULE, scope, day(0), BREACH, "+6");

        assertEquals(Action.ALREADY_SEEN, alerts.record(RULE, scope, day(0), BREACH, "+6").action());
    }

    @Test
    @DisplayName("a late observation of an older day is replayed in place, not lost and not taken as the newest")
    void lateOlderDay() {
        String scope = "vn.corr_late";
        alerts.record(RULE, scope, day(1), BREACH, "+6");
        alerts.record(RULE, scope, day(2), OK, "ok");

        // Replayed as B, B, O: fires on day 1 and one OK is not enough to close it.
        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(0), BREACH, "+5").action());

        assertEquals(Timestamp.from(day(1)), jdbc.queryForObject(
                "SELECT opened_at FROM ops.alert WHERE scope_key = ? AND status = 'OPEN'", Timestamp.class, scope));
        assertEquals(Timestamp.from(day(2)), jdbc.queryForObject(
                "SELECT last_observed_at FROM ops.alert_state WHERE scope_key = ?", Timestamp.class, scope));
    }

    @Test
    @DisplayName("after a correction the live evaluation continues from the corrected state")
    void liveAfterCorrection() {
        String scope = "vn.corr_live";
        alerts.record(RULE, scope, day(0), BREACH, "+6");
        alerts.record(RULE, scope, day(1), BREACH, "+6");
        alerts.record(RULE, scope, day(2), OK, "ok");
        alerts.record(RULE, scope, day(1), OK, "ok");   // corrected: B, O, O, never fired

        assertEquals(Action.NONE, alerts.record(RULE, scope, day(3), BREACH, "+6").action());
        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(4), BREACH, "+6").action());
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM ops.alert WHERE scope_key = ? AND status = 'OPEN'", Integer.class, scope));
    }

    @Test
    @DisplayName("a correction that turns the resolving day back into a breach reopens the same alert, no duplicate")
    void reopensSameEpisode() {
        String scope = "vn.corr_reopen";
        alerts.record(RULE, scope, day(0), BREACH, "+6");
        alerts.record(RULE, scope, day(1), BREACH, "+6");
        alerts.record(RULE, scope, day(2), OK, "ok");
        assertEquals(Action.RESOLVE, alerts.record(RULE, scope, day(3), OK, "ok").action());

        assertEquals(Action.FIRE, alerts.record(RULE, scope, day(3), BREACH, "+9").action());

        assertEquals(1, alertRows(scope));
        assertEquals("OPEN|2|+9", alert(scope, "status || '|' || occurrences || '|' || detail"));
        assertEquals(Timestamp.from(day(1)), jdbc.queryForObject(
                "SELECT opened_at FROM ops.alert WHERE scope_key = ?", Timestamp.class, scope));
    }

    @Test
    @DisplayName("a correction moving the firing day moves opened_at of the open alert")
    void correctionMovesOpenedAt() {
        String scope = "vn.corr_shift";
        alerts.record(RULE, scope, day(0), OK, "ok");
        alerts.record(RULE, scope, day(1), BREACH, "+6");
        alerts.record(RULE, scope, day(2), BREACH, "+6");   // fires on day 2
        alerts.record(RULE, scope, day(3), BREACH, "+6");

        assertEquals(Action.STILL_OPEN, alerts.record(RULE, scope, day(0), BREACH, "+6").action());

        assertEquals(Timestamp.from(day(1)), jdbc.queryForObject(
                "SELECT opened_at FROM ops.alert WHERE scope_key = ? AND status = 'OPEN'", Timestamp.class, scope));
    }

    @Test
    @DisplayName("a scope judged before V25 has no stored history: a correction is ignored, the open alert stays")
    void stateWithoutHistoryIsNotReplayed() {
        String scope = "vn.corr_legacy";
        alerts.record(RULE, scope, day(0), BREACH, "+6");
        alerts.record(RULE, scope, day(1), BREACH, "+6");
        // As V25 leaves a state that existed before it: no stored history, not replayable.
        jdbc.update("UPDATE ops.alert_state SET replayable = false WHERE scope_key = ?", scope);
        jdbc.update("DELETE FROM ops.alert_observation WHERE scope_key = ?", scope);
        alerts.record(RULE, scope, day(2), OK, "ok");

        assertEquals(Action.ALREADY_SEEN, alerts.record(RULE, scope, day(1), OK, "ok").action());

        assertEquals("OPEN", alert(scope, "status"));
    }

    private static String alert(String scope, String expression) {
        return jdbc.queryForObject("SELECT " + expression + " FROM ops.alert WHERE scope_key = ?",
                String.class, scope);
    }

    private static int alertRows(String scope) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ops.alert WHERE scope_key = ?", Integer.class, scope);
        return n == null ? 0 : n;
    }
}
