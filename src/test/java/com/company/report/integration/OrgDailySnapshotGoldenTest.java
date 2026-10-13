package com.company.report.integration;

import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.identityreport.adapter.out.PostgresOrgDailySnapshotWriterAdapter;
import com.company.report.identityreport.application.usecase.BuildOrgDailySnapshotService;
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
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden test of org_daily_snapshot (decision 008, Phase 5a): mock events → vehicle snapshot → fleet rollup →
 * org snapshot, 30 days in order, then every stored org row must equal org_daily_snapshot of
 * client-generator/ground_truth_identity.json. Users, memberships, drivers and logins come from V15.
 * <p>
 * The window is never modified after @BeforeAll; the other tests use days after it.
 */
@Testcontainers
class OrgDailySnapshotGoldenTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final int DAYS = 30;
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(DAYS - 1);
    private static final String ORG_COLUMNS = """
            CAST(snapshot_date AS text) AS snapshot_date, CAST(organization_id AS integer) AS organization_id,
            country_code, display_name, tax_code, industry, is_b2b, org_active,
            CAST(root_tenant_path AS text) AS root_tenant_path, tenant_count, branch_count, vehicle_count,
            driver_count, user_count, active_user_count, never_logged_in_count, logged_in_7d_count, is_new
            """;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static BuildOrgDailySnapshotService orgJob;

    @BeforeAll
    static void runPipelineOverWindow() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        BuildVehicleDailySnapshotService snapshotJob = new BuildVehicleDailySnapshotService(
                new PostgresVehicleStateSourceAdapter(jdbc), new PostgresVehicleSnapshotRepositoryAdapter(jdbc),
                recorder, history);
        BuildFleetDailyRollupService rollupJob =
                new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);
        orgJob = new BuildOrgDailySnapshotService(new PostgresOrgDailySnapshotWriterAdapter(jdbc), recorder, history);

        MockFleetEvents.loadEvents(jdbc);
        for (int d = 0; d < DAYS; d++) {
            LocalDate day = FIRST_DAY.plusDays(d);
            snapshotJob.build(day);
            rollupJob.build(day);
            orgJob.build(day);
        }
    }

    @Test
    @DisplayName("30 days: every stored org row equals ground_truth_identity.json, all 18 columns")
    void matchesGroundTruth() throws Exception {
        Map<String, Map<String, Object>> expected = new TreeMap<>();
        JsonNode truth = MockFleetEvents.JSON.readTree(new File("client-generator/ground_truth_identity.json"));
        for (JsonNode row : truth.get("org_daily_snapshot")) {
            expected.put(row.get("snapshot_date").asText() + " " + row.get("organization_id").asText(),
                    new TreeMap<>(MockFleetEvents.JSON.convertValue(row,
                            new TypeReference<LinkedHashMap<String, Object>>() {})));
        }
        Map<String, Map<String, Object>> actual = new TreeMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT " + ORG_COLUMNS
                + " FROM rpt.org_daily_snapshot WHERE snapshot_date BETWEEN ? AND ?", FIRST_DAY, LAST_DAY)) {
            actual.put(row.get("snapshot_date") + " " + row.get("organization_id"), new TreeMap<>(row));
        }

        assertEquals(78, expected.size(), "orgs 11/12 x 30 days + org 13 from 2026-09-05");
        assertEquals(expected.keySet(), actual.keySet(), "same (date, org) rows");
        for (String key : expected.keySet()) {
            assertEquals(expected.get(key), actual.get(key), key);
        }
    }

    @Test
    @DisplayName("invariant: org vehicle_count == fleet rollup total_vehicles at the org's root, every day")
    void vehicleCountMatchesRollupAtRoot() {
        List<Map<String, Object>> mismatches = jdbc.queryForList("""
                SELECT o.snapshot_date, o.organization_id, o.vehicle_count, r.total_vehicles
                FROM rpt.org_daily_snapshot o
                JOIN rpt.fleet_daily_rollup r
                  ON r.snapshot_date = o.snapshot_date AND r.scope_path = o.root_tenant_path
                WHERE o.snapshot_date BETWEEN ? AND ? AND o.vehicle_count <> r.total_vehicles
                """, FIRST_DAY, LAST_DAY);
        assertTrue(mismatches.isEmpty(), mismatches::toString);
        assertEquals(60, jdbc.queryForObject("""
                SELECT count(*) FROM rpt.org_daily_snapshot o
                JOIN rpt.fleet_daily_rollup r ON r.snapshot_date = o.snapshot_date AND r.scope_path = o.root_tenant_path
                WHERE o.snapshot_date BETWEEN ? AND ?
                """, Integer.class, FIRST_DAY, LAST_DAY), "orgs 11 and 12 checked on all 30 days");
    }

    @Test
    @DisplayName("org created mid-period without tenant: new on its first day only, no root, 0 vehicles")
    void orgWithoutTenantCreatedMidPeriod() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT CAST(snapshot_date AS text) AS day, is_new, root_tenant_path, vehicle_count, tenant_count
                FROM rpt.org_daily_snapshot WHERE organization_id = 13 ORDER BY snapshot_date
                """);

        assertEquals("2026-09-05", rows.get(0).get("day"));
        assertEquals(true, rows.get(0).get("is_new"));
        assertEquals(false, rows.get(1).get("is_new"));
        assertNull(rows.get(0).get("root_tenant_path"));
        assertEquals(0, rows.get(0).get("vehicle_count"));
        assertEquals(0, rows.get(0).get("tenant_count"));
    }

    @Test
    @DisplayName("3 executions of the org snapshot of a day: same business rows, source untouched, last run's lineage")
    void threeExecutionsKeepBusinessRowsUnchanged() {
        LocalDate day = LocalDate.of(2026, 9, 10);
        String sql = "SELECT " + ORG_COLUMNS + " FROM rpt.org_daily_snapshot WHERE snapshot_date = ? ORDER BY organization_id";
        List<Map<String, Object>> before = jdbc.queryForList(sql, day);   // execution 1 ran in @BeforeAll
        int events = ReplayChecks.ingestEventCount(jdbc);

        for (int replay = 0; replay < ReplayChecks.REPLAYS; replay++) {
            orgJob.build(day);
            assertEquals(before, jdbc.queryForList(sql, day), "replay " + (replay + 1));
        }

        assertEquals(events, ReplayChecks.ingestEventCount(jdbc), "raw events unchanged");
        ReplayChecks.assertRanThreeTimesWithLatestLineage(jdbc, BuildOrgDailySnapshotService.JOB_NAME,
                "rpt.org_daily_snapshot", day);
    }

    @Test
    @DisplayName("org snapshot of a day whose vehicle snapshot never ran fails and writes nothing")
    void failsWithoutVehicleSnapshot() {
        LocalDate day = LocalDate.of(2026, 10, 5);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> orgJob.build(day));

        assertTrue(e.getMessage().startsWith("missing vehicle snapshot for 2026-10-05"));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM rpt.org_daily_snapshot WHERE snapshot_date = ?", Integer.class, day));
    }
}
