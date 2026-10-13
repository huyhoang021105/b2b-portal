package com.company.report.integration;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.identityreport.adapter.out.PostgresDimTenantRefreshAdapter;
import com.company.report.identityreport.application.usecase.DimTenantRefreshService;
import com.company.report.shared.ScopePath;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden test of the whole fleet pipeline (decision 008, Phase 4): mock events → vehicle snapshot job →
 * fleet rollup job, 30 days in order, then every stored rollup row (30 days × 7 nodes, 16 columns) must
 * equal client-generator/ground_truth_fleet.json plus the driver columns of ground_truth_identity.json.
 * <p>
 * The window is never modified after @BeforeAll; the other tests use days after it.
 */
@Testcontainers
class FleetDailyRollupGoldenTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final int DAYS = 30;
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(DAYS - 1);
    private static final String ROLLUP_COLUMNS = """
            CAST(snapshot_date AS text) AS snapshot_date, CAST(scope_path AS text) AS scope_path,
            total_vehicles, operational_count, maintenance_count, retired_count,
            assigned_count, unassigned_count, unassigned_over_7d,
            added_1d, removed_1d, added_7d, removed_7d,
            total_drivers, drivers_active, drivers_unassigned
            """;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static BuildVehicleDailySnapshotService snapshotJob;
    private static BuildFleetDailyRollupService rollupJob;
    private static DimTenantRefreshService dimTenantRefresh;
    private static PostgresFleetDailyRollupQueryAdapter api;

    @BeforeAll
    static void runPipelineOverWindow() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        snapshotJob = new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history);
        rollupJob = new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);
        dimTenantRefresh = new DimTenantRefreshService(new PostgresDimTenantRefreshAdapter(jdbc), recorder);
        api = new PostgresFleetDailyRollupQueryAdapter(jdbc);

        MockFleetEvents.loadEvents(jdbc);
        for (int d = 0; d < DAYS; d++) {
            snapshotJob.build(FIRST_DAY.plusDays(d));
            rollupJob.build(FIRST_DAY.plusDays(d));
        }
    }

    @Test
    @DisplayName("30 days x 7 nodes: every stored rollup row equals the ground truth, all 16 columns")
    void matchesGroundTruth() throws Exception {
        Map<String, Map<String, Object>> expected = expectedRows();
        Map<String, Map<String, Object>> actual = new TreeMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT " + ROLLUP_COLUMNS
                + " FROM rpt.fleet_daily_rollup WHERE snapshot_date BETWEEN ? AND ?", FIRST_DAY, LAST_DAY)) {
            actual.put(row.get("snapshot_date") + " " + row.get("scope_path"), new TreeMap<>(row));
        }

        assertEquals(DAYS * 7, expected.size(), "ground truth has 210 rows");
        assertEquals(expected.keySet(), actual.keySet(), "same (date, scope) rows");
        for (String key : expected.keySet()) {
            assertEquals(expected.get(key), actual.get(key), key);
        }
    }

    @Test
    @DisplayName("added/removed are NULL without a D-1 / D-7 snapshot, numbers once the baseline exists")
    void missingBaselineGivesNull() {
        Map<String, Object> firstDay = rollupRow(FIRST_DAY, "vn");
        assertNull(firstDay.get("added_1d"));
        assertNull(firstDay.get("removed_7d"));
        assertNull(rollupRow(FIRST_DAY.plusDays(6), "vn").get("added_7d"), "D-7 is before the first day");
        assertNotNull(rollupRow(FIRST_DAY.plusDays(7), "vn").get("added_7d"));
        assertNotNull(rollupRow(FIRST_DAY.plusDays(1), "vn").get("added_1d"));
    }

    @Test
    @DisplayName("API reads the stored rows: the requested node and its subtree, drivers included")
    void apiReadsStoredRollup() {
        LocalDate day = LocalDate.of(2026, 9, 8);

        List<FleetDailyRollup> rows = api.findByDate(day, new ScopeFilter(ScopePath.parse("vn.xanh_ha_noi"), true));

        assertEquals(List.of("vn.xanh_ha_noi", "vn.xanh_ha_noi.cau_giay", "vn.xanh_ha_noi.long_bien"),
                rows.stream().map(r -> r.scopePath().toString()).toList());
        Map<String, Object> stored = rollupRow(day, "vn.xanh_ha_noi");
        assertEquals(stored.get("total_vehicles"), rows.get(0).totalVehicles());
        assertEquals(stored.get("drivers_unassigned"), rows.get(0).driversUnassigned());
        assertTrue(api.findByDate(LocalDate.of(2030, 1, 1), new ScopeFilter(ScopePath.of("vn"), true)).isEmpty(), "day never built");
    }

    @Test
    @DisplayName("3 executions of the rollup of a day: same business rows, source untouched, last run's lineage")
    void threeExecutionsKeepBusinessRowsUnchanged() {
        LocalDate day = LocalDate.of(2026, 9, 10);
        List<Map<String, Object>> before = rollupRows(day);   // execution 1 ran in @BeforeAll
        int events = ReplayChecks.ingestEventCount(jdbc);

        for (int replay = 0; replay < ReplayChecks.REPLAYS; replay++) {
            rollupJob.build(day);
            assertEquals(before, rollupRows(day), "replay " + (replay + 1));
        }

        assertEquals(events, ReplayChecks.ingestEventCount(jdbc), "raw events unchanged");
        ReplayChecks.assertRanThreeTimesWithLatestLineage(jdbc, BuildFleetDailyRollupService.JOB_NAME,
                "rpt.fleet_daily_rollup", day);
    }

    @Test
    @DisplayName("rollup of a day whose vehicle snapshot never ran fails and writes nothing")
    void rollupWithoutSnapshotFails() {
        LocalDate day = LocalDate.of(2026, 10, 5);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> rollupJob.build(day));

        assertTrue(e.getMessage().startsWith("missing vehicle snapshot for 2026-10-05"));
        assertEquals("FAILED", jdbc.queryForObject(
                "SELECT status FROM ops.job_run_log WHERE job_name = 'fleet_daily_rollup' AND target_date = ?",
                String.class, day));
        assertTrue(rollupRows(day).isEmpty());
    }

    @Test
    @DisplayName("day with no new event keeps every vehicle; a node with 0 vehicles still gets an all-zero row")
    void quietDayAndEmptyNode() {
        LocalDate day = LAST_DAY.plusDays(1);   // 2026-09-23: the mock stream has no event that day
        jdbc.update("""
                INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id,
                                             org_unit_type, display_name, organization_id)
                VALUES (8, 'vn', 'vn.xanh_ha_noi.ba_dinh', 2, 'FLEET', 'BRANCH', 'Ba Dinh', 11)
                """);
        try {
            dimTenantRefresh.refresh(day);
            snapshotJob.build(day);
            rollupJob.build(day);

            String vehicles = "SELECT vehicle_id, status, driver_id, CAST(owning_tenant_path AS text) AS path "
                    + "FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? ORDER BY vehicle_id";
            assertEquals(jdbc.queryForList(vehicles, LAST_DAY), jdbc.queryForList(vehicles, day),
                    "no event: every vehicle keeps its state");

            assertEquals(8, rollupRows(day).size(), "7 nodes + the new empty one");
            for (String scope : List.of("vn", "vn.xanh_ha_noi", "vn.gsm_sai_gon.quan_7")) {
                assertEquals(rollupRow(LAST_DAY, scope).get("total_vehicles"), rollupRow(day, scope).get("total_vehicles"));
                assertEquals(0, rollupRow(day, scope).get("added_1d"));
                assertEquals(0, rollupRow(day, scope).get("removed_1d"));
            }
            Map<String, Object> empty = rollupRow(day, "vn.xanh_ha_noi.ba_dinh");
            for (String column : List.of("total_vehicles", "operational_count", "maintenance_count", "retired_count",
                    "assigned_count", "unassigned_count", "unassigned_over_7d", "added_1d", "removed_1d",
                    "total_drivers", "drivers_active", "drivers_unassigned")) {
                assertEquals(0, empty.get(column), column);
            }
        } finally {
            // Keep the tree at 7 nodes for the other tests (the rerun test rebuilds a day).
            jdbc.update("DELETE FROM rpt.dim_tenant WHERE tenant_id = 8");
            jdbc.update("DELETE FROM identity.tenant WHERE id = 8");
        }
    }

    private static Map<String, Map<String, Object>> expectedRows() throws Exception {
        Map<String, Map<String, Object>> rows = new TreeMap<>();
        JsonNode fleet = MockFleetEvents.JSON.readTree(new File("client-generator/ground_truth_fleet.json"));
        for (JsonNode row : fleet.get("fleet_daily_rollup")) {
            rows.put(key(row), new TreeMap<>(MockFleetEvents.JSON.convertValue(row,
                    new TypeReference<LinkedHashMap<String, Object>>() {})));
        }
        JsonNode identity = MockFleetEvents.JSON.readTree(new File("client-generator/ground_truth_identity.json"));
        for (JsonNode row : identity.get("fleet_daily_rollup_drivers")) {
            Map<String, Object> target = rows.get(key(row));
            target.put("total_drivers", row.get("total_drivers").asInt());
            target.put("drivers_active", row.get("drivers_active").asInt());
            target.put("drivers_unassigned", row.get("drivers_unassigned").asInt());
        }
        return rows;
    }

    private static String key(JsonNode row) {
        return row.get("snapshot_date").asText() + " " + row.get("scope_path").asText();
    }

    private static Map<String, Object> rollupRow(LocalDate day, String scope) {
        return jdbc.queryForMap("SELECT " + ROLLUP_COLUMNS
                + " FROM rpt.fleet_daily_rollup WHERE snapshot_date = ? AND scope_path = CAST(? AS ltree)", day, scope);
    }

    private static List<Map<String, Object>> rollupRows(LocalDate day) {
        return jdbc.queryForList("SELECT " + ROLLUP_COLUMNS
                + " FROM rpt.fleet_daily_rollup WHERE snapshot_date = ? ORDER BY scope_path", day);
    }
}
