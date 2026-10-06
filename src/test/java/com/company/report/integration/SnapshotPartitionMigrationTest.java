package com.company.report.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V17 (partitioning rpt.vehicle_daily_snapshot) and V18 (ingest_event BRIN) on a DB that already has
 * snapshot rows: migrate to V15, insert rows, then migrate to the latest version.
 * The golden tests run on the partitioned table too, which shows the numbers did not change.
 */
@Testcontainers
class SnapshotPartitionMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrateWithExistingRows() {
        flyway("15").migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        // Rows written by the jobs before V17: one in August, one in September, one far outside.
        for (String day : List.of("2026-08-24", "2026-09-10", "2030-01-01")) {
            jdbc.update("""
                    INSERT INTO rpt.vehicle_daily_snapshot (snapshot_date, vehicle_id, country_code, owning_tenant_id,
                        owning_tenant_path, vin, status, has_active_driver, driver_id, unassigned_days, is_new, status_changed)
                    VALUES (CAST(? AS date), 1001, 'vn', 3, 'vn.xanh_ha_noi.cau_giay', 'RLLV0000000001001',
                            'OPERATIONAL', true, 5001, 0, false, false)
                    """, day);
        }
        flyway("latest").migrate();
    }

    @Test
    @DisplayName("rows written before V17 are all still there after it")
    void existingRowsAreKept() {
        assertEquals(List.of("2026-08-24", "2026-09-10", "2030-01-01"), jdbc.queryForList(
                "SELECT CAST(snapshot_date AS text) FROM rpt.vehicle_daily_snapshot ORDER BY snapshot_date", String.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM pg_tables WHERE tablename = 'vehicle_daily_snapshot_unpartitioned'", Integer.class));
    }

    @Test
    @DisplayName("partitioned by month 2026-08..2027-12 plus DEFAULT; each row lands in its month")
    void rowsLandInTheirMonth() {
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM pg_partitioned_table p JOIN pg_class c ON c.oid = p.partrelid
                WHERE c.relname = 'vehicle_daily_snapshot'
                """, Integer.class));
        assertEquals(18, jdbc.queryForObject(
                "SELECT count(*) FROM pg_inherits WHERE inhparent = 'rpt.vehicle_daily_snapshot'::regclass",
                Integer.class), "17 months + DEFAULT");

        Map<String, String> partitionOf = new TreeMap<>();
        jdbc.query("SELECT CAST(snapshot_date AS text) AS d, CAST(tableoid::regclass AS text) AS p "
                        + "FROM rpt.vehicle_daily_snapshot",
                rs -> {
                    partitionOf.put(rs.getString("d"), rs.getString("p"));
                });
        assertEquals(Map.of("2026-08-24", "rpt.vehicle_daily_snapshot_y2026m08",
                "2026-09-10", "rpt.vehicle_daily_snapshot_y2026m09",
                "2030-01-01", "rpt.vehicle_daily_snapshot_default"), partitionOf);
    }

    @Test
    @DisplayName("a one-day filter scans only that month's partition (partition pruning)")
    void oneDayQueryIsPruned() {
        String plan = String.join("\n", jdbc.queryForList(
                "EXPLAIN SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = DATE '2026-09-10'",
                String.class));

        assertTrue(plan.contains("vehicle_daily_snapshot_y2026m09"), plan);
        assertFalse(plan.contains("vehicle_daily_snapshot_y2026m08"), plan);
        assertFalse(plan.contains("vehicle_daily_snapshot_default"), plan);
    }

    @Test
    @DisplayName("V7/V11 indexes are back on the partitioned table; V18 BRIN exists on ingest_event")
    void indexesExist() {
        List<String> snapshotIndexes = jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'rpt' AND tablename = 'vehicle_daily_snapshot' "
                        + "ORDER BY indexname", String.class);
        assertEquals(List.of("idx_vehicle_daily_snapshot_date_path_gist", "idx_vehicle_daily_snapshot_status",
                "idx_vehicle_daily_snapshot_tenant_path_gist", "vehicle_daily_snapshot_pkey"), snapshotIndexes);

        List<String> ingestIndexes = jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'ops' AND tablename = 'ingest_event'", String.class);
        assertTrue(ingestIndexes.contains("idx_ingest_event_occurred_at_brin"), ingestIndexes.toString());
        // Measured and left out (docs/explain-w3-j1.md): the planner did not use it, and its cast broke ingest.
        assertFalse(ingestIndexes.contains("idx_ingest_event_vehicle_state_last"), ingestIndexes.toString());
    }

    private static Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .target(target)
                .load();
    }
}
