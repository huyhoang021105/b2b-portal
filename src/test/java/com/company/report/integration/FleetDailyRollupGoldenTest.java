package com.company.report.integration;

import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupQueryAdapter;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Golden test: the native rollup query on a real Postgres (all Flyway migrations)
 * must reproduce client-generator/ground_truth_fleet.json cell by cell for one day.
 * <p>
 * The snapshot job is week 3 work, so rpt.vehicle_daily_snapshot is filled from the
 * generator's own snapshots (fleet/snapshots-seed42.csv) for D, D-1 and D-7.
 * Regenerate both files with: python3 client-generator/fleet_generator.py
 * --snapshots-out src/test/resources/fleet/snapshots-seed42.csv --snapshot-dates 2026-09-01,2026-09-07,2026-09-08
 */
@Testcontainers
class FleetDailyRollupGoldenTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 8);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres");

    private static JdbcTemplate jdbc;
    private static PostgresFleetDailyRollupQueryAdapter adapter;

    @BeforeAll
    static void migrateAndSeed() throws Exception {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        adapter = new PostgresFleetDailyRollupQueryAdapter(jdbc);

        // The fixed tenant tree of decision 007 section 5.
        jdbc.update("INSERT INTO identity.biz_type (id, tier, display_name) VALUES "
                + "('HQ', 'SYSTEM', 'HQ'), ('FLEET', 'BUSINESS', 'Fleet') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO identity.organization (id, country_code, slug, display_name) VALUES "
                + "(11, 'vn', 'xanh-ha-noi', 'DNVT Xanh Ha Noi'), (12, 'vn', 'gsm-sai-gon', 'DNVT GSM Sai Gon') ON CONFLICT DO NOTHING");
        jdbc.update("""
                INSERT INTO identity.tenant (id, country_code, tenant_path, parent_tenant_id, biz_type_id,
                                             org_unit_type, display_name, organization_id) VALUES
                (1, 'vn', 'vn',                       NULL, 'HQ',    NULL,     'Viet Nam',    NULL),
                (2, 'vn', 'vn.xanh_ha_noi',           1,    'FLEET', 'REGION', 'Xanh Ha Noi', 11),
                (3, 'vn', 'vn.xanh_ha_noi.cau_giay',  2,    'FLEET', 'BRANCH', 'Cau Giay',    11),
                (4, 'vn', 'vn.xanh_ha_noi.long_bien', 2,    'FLEET', 'BRANCH', 'Long Bien',   11),
                (5, 'vn', 'vn.gsm_sai_gon',           1,    'FLEET', 'REGION', 'GSM Sai Gon', 12),
                (6, 'vn', 'vn.gsm_sai_gon.quan_1',    5,    'FLEET', 'BRANCH', 'Quan 1',      12),
                (7, 'vn', 'vn.gsm_sai_gon.quan_7',    5,    'FLEET', 'BRANCH', 'Quan 7',      12)
                ON CONFLICT DO NOTHING
                """);
        jdbc.update("""
                INSERT INTO rpt.dim_tenant (tenant_id, tenant_path, country_code, organization_id,
                                            org_unit_type, display_name, parent_tenant_id)
                SELECT id, tenant_path, country_code, organization_id, org_unit_type, display_name, parent_tenant_id
                FROM identity.tenant
                ON CONFLICT DO NOTHING
                """);
        loadSnapshots();
    }

    private static void loadSnapshots() throws Exception {
        List<Object[]> rows = new ArrayList<>();
        try (var in = FleetDailyRollupGoldenTest.class.getResourceAsStream("/fleet/snapshots-seed42.csv");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            reader.readLine(); // header
            for (String line; (line = reader.readLine()) != null; ) {
                String[] c = line.split(",", -1);
                Long driverId = c[4].isEmpty() ? null : Long.valueOf(c[4]);
                rows.add(new Object[]{LocalDate.parse(c[0]), Long.valueOf(c[1]), "RLLV" + c[1], c[3],
                        driverId != null, driverId, Integer.valueOf(c[5]),
                        Boolean.valueOf(c[6]), Boolean.valueOf(c[7]), c[2]});
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO rpt.vehicle_daily_snapshot (snapshot_date, vehicle_id, country_code, owning_tenant_id,
                    owning_tenant_path, vin, status, has_active_driver, driver_id, unassigned_days, is_new, status_changed)
                SELECT ?, ?, t.country_code, t.id, t.tenant_path, ?, ?, ?, ?, ?, ?, ?
                FROM identity.tenant t WHERE t.tenant_path = CAST(? AS ltree)
                """, rows, new int[]{Types.DATE, Types.BIGINT, Types.VARCHAR, Types.VARCHAR, Types.BOOLEAN,
                Types.BIGINT, Types.INTEGER, Types.BOOLEAN, Types.BOOLEAN, Types.VARCHAR});
        for (LocalDate d : List.of(DAY.minusDays(7), DAY.minusDays(1), DAY)) {
            jdbc.update("INSERT INTO ops.job_run_log (job_name, target_date, status) VALUES (?, ?, 'SUCCESS')",
                    "fleet_vehicle_snapshot", d);
        }
    }

    @Test
    @DisplayName("rollup of 2026-09-08 matches ground_truth_fleet.json for every scope and column")
    void matchesGroundTruth() throws Exception {
        JsonNode truth = new ObjectMapper().readTree(new File("client-generator/ground_truth_fleet.json"));
        List<Map<String, Object>> expected = new ArrayList<>();
        for (JsonNode row : truth.get("fleet_daily_rollup")) {
            if (row.get("snapshot_date").asText().equals(DAY.toString())) {
                expected.add(new ObjectMapper().convertValue(row, new TypeReference<LinkedHashMap<String, Object>>() {}));
            }
        }
        expected.sort((a, b) -> a.get("scope_path").toString().compareTo(b.get("scope_path").toString()));

        List<Map<String, Object>> actual = adapter.computeForDate(DAY, ScopePath.of("vn")).stream()
                .map(FleetDailyRollupGoldenTest::asTruthRow).toList();

        assertEquals(7, actual.size(), "one row per tenant node");
        assertEquals(expected, actual);
    }

    @Test
    @DisplayName("scope filter returns only the requested node and its descendants")
    void scopeFilterKeepsSubtree() {
        List<String> scopes = adapter.computeForDate(DAY, ScopePath.parse("vn.xanh_ha_noi")).stream()
                .map(r -> r.scopePath().toString()).toList();
        assertEquals(List.of("vn.xanh_ha_noi", "vn.xanh_ha_noi.cau_giay", "vn.xanh_ha_noi.long_bien"), scopes);
    }

    @Test
    @DisplayName("added/removed are NULL (unknown), not 0, when the baseline snapshot never ran")
    void missingBaselineGivesNull() {
        FleetDailyRollup first = adapter.computeForDate(DAY.minusDays(7), ScopePath.of("vn")).get(0);
        assertNull(first.added1d());
        assertNull(first.removed7d());
    }

    private static Map<String, Object> asTruthRow(FleetDailyRollup r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("added_1d", r.added1d());
        m.put("added_7d", r.added7d());
        m.put("assigned_count", r.assignedCount());
        m.put("maintenance_count", r.maintenanceCount());
        m.put("operational_count", r.operationalCount());
        m.put("removed_1d", r.removed1d());
        m.put("removed_7d", r.removed7d());
        m.put("retired_count", r.retiredCount());
        m.put("scope_path", r.scopePath().toString());
        m.put("snapshot_date", r.snapshotDate().toString());
        m.put("total_vehicles", r.totalVehicles());
        m.put("unassigned_count", r.unassignedCount());
        m.put("unassigned_over_7d", r.unassignedOver7d());
        return m;
    }
}
