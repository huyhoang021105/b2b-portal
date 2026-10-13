package com.company.report.integration;

import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.identityreport.adapter.out.PostgresOrgDailySnapshotWriterAdapter;
import com.company.report.identityreport.adapter.out.PostgresUserDailySnapshotWriterAdapter;
import com.company.report.identityreport.application.usecase.BuildOrgDailySnapshotService;
import com.company.report.identityreport.application.usecase.BuildUserDailySnapshotService;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.File;
import java.sql.Array;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden test of user_daily_snapshot (decision 008, Phase 5b): builds 30 days, then every stored user row
 * must equal user_daily_snapshot of client-generator/ground_truth_identity.json (users, memberships, roles
 * and logins from V15). The org snapshot is built too, to check both jobs count the same users.
 * <p>
 * The window is never modified after @BeforeAll; the other tests use days after it.
 */
@Testcontainers
class UserDailySnapshotGoldenTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final int DAYS = 30;
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(DAYS - 1);
    private static final File GROUND_TRUTH = new File("client-generator/ground_truth_identity.json");
    // Timestamps as the generator writes them: ISO-8601 at +07:00, whole seconds.
    private static final String USER_COLUMNS = """
            CAST(snapshot_date AS text) AS snapshot_date, CAST(user_account_id AS integer) AS user_account_id,
            CAST(organization_id AS integer) AS organization_id, CAST(tenant_path AS text) AS tenant_path,
            email_domain, display_name, account_active, role_codes,
            to_char(first_login_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYY-MM-DD"T"HH24:MI:SS"+07:00"') AS first_login_at,
            to_char(last_login_at AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYY-MM-DD"T"HH24:MI:SS"+07:00"') AS last_login_at,
            days_since_login, scope_mode, membership_status
            """;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static BuildUserDailySnapshotService userJob;

    @BeforeAll
    static void buildWindow() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        BuildVehicleDailySnapshotService snapshotJob = new BuildVehicleDailySnapshotService(
                new PostgresVehicleStateSourceAdapter(jdbc), new PostgresVehicleSnapshotRepositoryAdapter(jdbc),
                recorder, history);
        BuildOrgDailySnapshotService orgJob =
                new BuildOrgDailySnapshotService(new PostgresOrgDailySnapshotWriterAdapter(jdbc), recorder, history);
        userJob = new BuildUserDailySnapshotService(new PostgresUserDailySnapshotWriterAdapter(jdbc), recorder);

        MockFleetEvents.loadEvents(jdbc);
        for (int d = 0; d < DAYS; d++) {
            LocalDate day = FIRST_DAY.plusDays(d);
            snapshotJob.build(day);
            orgJob.build(day);
            userJob.build(day);
        }
    }

    @Test
    @DisplayName("30 days: every stored user row equals ground_truth_identity.json, all 13 columns")
    void matchesGroundTruth() throws Exception {
        Map<String, Map<String, Object>> expected = new TreeMap<>();
        for (JsonNode row : MockFleetEvents.JSON.readTree(GROUND_TRUTH).get("user_daily_snapshot")) {
            expected.put(row.get("snapshot_date").asText() + " " + row.get("user_account_id").asText(),
                    new TreeMap<>(MockFleetEvents.JSON.convertValue(row,
                            new TypeReference<LinkedHashMap<String, Object>>() {})));
        }
        Map<String, Map<String, Object>> actual = new TreeMap<>();
        for (Map<String, Object> row : userRows("snapshot_date BETWEEN ? AND ?", FIRST_DAY, LAST_DAY)) {
            actual.put(row.get("snapshot_date") + " " + row.get("user_account_id"), row);
        }

        assertEquals(2562, expected.size(), "users existing on each of the 30 days");
        assertEquals(expected.keySet(), actual.keySet(), "same (date, user) rows");
        for (String key : expected.keySet()) {
            assertEquals(expected.get(key), actual.get(key), key);
        }
    }

    @Test
    @DisplayName("email_domain: only the part after '@', lower case; NULL without email or '@'; never the address")
    void emailDomainEdgeCases() throws Exception {
        JsonNode scenarios = MockFleetEvents.JSON.readTree(GROUND_TRUTH).get("scenarios");
        for (JsonNode user : scenarios.get("email_domain_null")) {
            assertEquals(0, count("SELECT count(*) FROM rpt.user_daily_snapshot WHERE user_account_id = ? "
                    + "AND email_domain IS NOT NULL", user.asLong()), "user " + user);
        }
        for (JsonNode user : scenarios.get("email_domain_lowercased")) {
            assertEquals(0, count("""
                    SELECT count(*) FROM rpt.user_daily_snapshot s JOIN identity.user_account u ON u.id = s.user_account_id
                    WHERE s.user_account_id = ? AND (s.email_domain <> lower(s.email_domain)
                                                    OR u.email NOT LIKE '%@' || upper(s.email_domain))
                    """, user.asLong()), "user " + user);
        }
        assertEquals(0, count("SELECT count(*) FROM rpt.user_daily_snapshot WHERE email_domain LIKE '%@%'"));
    }

    @Test
    @DisplayName("every day and org: users counted by user_daily_snapshot == org_daily_snapshot.user_count")
    void userRowsAgreeWithOrgSnapshot() {
        List<Map<String, Object>> mismatches = jdbc.queryForList("""
                SELECT o.snapshot_date, o.organization_id, o.user_count, o.active_user_count,
                       count(u.user_account_id) AS users, count(*) FILTER (WHERE u.account_active) AS active_users
                FROM rpt.org_daily_snapshot o
                LEFT JOIN rpt.user_daily_snapshot u
                       ON u.snapshot_date = o.snapshot_date AND u.organization_id = o.organization_id
                WHERE o.snapshot_date BETWEEN ? AND ?
                GROUP BY o.snapshot_date, o.organization_id, o.user_count, o.active_user_count
                HAVING count(u.user_account_id) <> o.user_count
                    OR count(*) FILTER (WHERE u.account_active) <> o.active_user_count
                """, FIRST_DAY, LAST_DAY);
        assertTrue(mismatches.isEmpty(), mismatches::toString);
    }

    @Test
    @DisplayName("3 executions of a day: same business rows, source untouched, last run's lineage")
    void threeExecutionsKeepBusinessRowsUnchanged() throws Exception {
        LocalDate day = LocalDate.of(2026, 9, 10);
        List<Map<String, Object>> before = userRows("snapshot_date = ?", day);   // execution 1 ran in @BeforeAll
        int events = ReplayChecks.ingestEventCount(jdbc);

        for (int replay = 0; replay < ReplayChecks.REPLAYS; replay++) {
            userJob.build(day);
            assertEquals(before, userRows("snapshot_date = ?", day), "replay " + (replay + 1));
        }

        assertEquals(events, ReplayChecks.ingestEventCount(jdbc), "raw events unchanged");
        ReplayChecks.assertRanThreeTimesWithLatestLineage(jdbc, BuildUserDailySnapshotService.JOB_NAME,
                "rpt.user_daily_snapshot", day);
    }

    @Test
    @DisplayName("needs no earlier day: a lone day after the window builds on its own")
    void buildsAnyDayAlone() {
        LocalDate day = LocalDate.of(2026, 10, 5);

        int rows = userJob.build(day);

        assertEquals(90, rows, "all 90 mock users exist by then");
        assertEquals("SUCCESS", jdbc.queryForObject(
                "SELECT status FROM ops.job_run_log WHERE job_name = 'user_daily_snapshot' AND target_date = ?",
                String.class, day));
    }

    // role_codes comes back as java.sql.Array; turn it into a List to compare with the JSON array.
    private static List<Map<String, Object>> userRows(String where, Object... args) throws SQLException {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT " + USER_COLUMNS + " FROM rpt.user_daily_snapshot WHERE "
                + where + " ORDER BY snapshot_date, user_account_id", args);
        List<Map<String, Object>> converted = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> copy = new TreeMap<>(row);
            copy.put("role_codes", Arrays.asList((String[]) ((Array) row.get("role_codes")).getArray()));
            converted.add(copy);
        }
        return converted;
    }

    private static int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
