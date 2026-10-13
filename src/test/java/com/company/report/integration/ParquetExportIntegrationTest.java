package com.company.report.integration;

import com.company.report.dataexport.adapter.out.DuckDbParquetExporter;
import com.company.report.dataexport.application.usecase.ParquetExportService;
import com.company.report.dataexport.domain.ExportDataset;
import com.company.report.dataexport.domain.ExportManifest;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parquet export of one golden day on PostgreSQL, read back with DuckDB's read_parquet (a reader separate from
 * the writer's in-memory table): schema, row count, every value and the manifest match SQL on the database.
 */
@Testcontainers
class ParquetExportIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 24);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static ParquetExportService exports;
    private static PostgresJobRunRecorder recorder;

    @BeforeAll
    static void buildDay() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        MockFleetEvents.loadEvents(jdbc);
        new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history).build(DAY);
        new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history).build(DAY);
        exports = new ParquetExportService(new DuckDbParquetExporter(jdbc, new ObjectMapper()));
    }

    @Test
    @DisplayName("fleet rollup of a subtree: same rows and values as SQL, typed columns, siblings left out")
    void fleetRollupRoundTrip(@TempDir Path dir) throws Exception {
        ExportManifest manifest = exports.export("fleet_daily_rollup", DAY, "vn.xanh_ha_noi", dir);

        List<Map<String, Object>> expected = jdbc.queryForList("""
                SELECT CAST(scope_path AS text) AS scope_path, total_vehicles, unassigned_over_7d, removed_1d,
                       CAST(job_run_id AS text) AS job_run_id
                FROM rpt.fleet_daily_rollup WHERE snapshot_date = ? AND scope_path <@ 'vn.xanh_ha_noi'
                ORDER BY scope_path""", DAY);
        List<Map<String, Object>> actual = parquet(manifest.parquetFile(), """
                SELECT scope_path, total_vehicles, unassigned_over_7d, removed_1d, job_run_id
                FROM read_parquet(?) ORDER BY scope_path""");

        assertEquals(3, expected.size());
        assertEquals(expected.toString(), actual.toString());
        assertEquals(expected.size(), manifest.rows());
        Map<String, String> types = types(manifest.parquetFile());
        assertEquals("DATE", types.get("snapshot_date"));
        assertEquals("INTEGER", types.get("total_vehicles"));
        assertEquals("VARCHAR", types.get("scope_path"));
    }

    @Test
    @DisplayName("vehicle snapshot: count and values match SQL, no driver name column (PII)")
    void vehicleSnapshotRoundTrip(@TempDir Path dir) throws Exception {
        ExportManifest manifest = exports.export("vehicle_daily_snapshot", DAY, "vn", dir);

        List<Map<String, Object>> expected = jdbc.queryForList("""
                SELECT vehicle_id, CAST(owning_tenant_path AS text) AS owning_tenant_path, status,
                       has_active_driver, unassigned_days
                FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? ORDER BY vehicle_id""", DAY);
        List<Map<String, Object>> actual = parquet(manifest.parquetFile(), """
                SELECT vehicle_id, owning_tenant_path, status, has_active_driver, unassigned_days
                FROM read_parquet(?) ORDER BY vehicle_id""");

        assertFalse(expected.isEmpty());
        assertEquals(expected.toString(), actual.toString());
        assertFalse(types(manifest.parquetFile()).containsKey("driver_display"));
        assertEquals("BIGINT", types(manifest.parquetFile()).get("vehicle_id"));
    }

    @Test
    @DisplayName("manifest next to the file: day, scope, rows, lineage, data_as_of and the file's sha256")
    void manifestDescribesTheFile(@TempDir Path dir) throws Exception {
        ExportManifest manifest = exports.export("fleet_daily_rollup", DAY, "vn", dir);

        JsonNode json = new ObjectMapper().readTree(dir.resolve("fleet_daily_rollup_2026-08-24_vn.manifest.json").toFile());
        byte[] bytes = Files.readAllBytes(Path.of(manifest.parquetFile()));
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));

        assertEquals("fleet_daily_rollup", json.get("dataset").asText());
        assertEquals("2026-08-24", json.get("snapshot_date").asText());
        assertEquals("vn", json.get("scope").asText());
        assertEquals(7, json.get("rows").asInt());
        assertEquals(sha, json.get("sha256").asText());
        assertFalse(json.get("data_as_of").isNull());
        assertEquals(1, json.get("job_run_ids").size());
        assertTrue(json.get("columns").size() >= 16);
    }

    @Test
    @DisplayName("refused: a day the job never built, an unknown dataset, a malformed scope")
    void refusesBadRequests(@TempDir Path dir) {
        assertThrows(IllegalStateException.class,
                () -> exports.export("fleet_daily_rollup", DAY.plusDays(30), "vn", dir));
        assertThrows(IllegalArgumentException.class, () -> exports.export("user_daily_snapshot", DAY, "vn", dir));
        assertThrows(IllegalArgumentException.class, () -> exports.export("fleet_daily_rollup", DAY, "vn'; --", dir));
        assertEquals(List.of(ExportDataset.FLEET_DAILY_ROLLUP, ExportDataset.VEHICLE_DAILY_SNAPSHOT),
                List.of(ExportDataset.values()));
    }

    @Test
    @DisplayName("a missing output directory is created; only the final files remain, no temp files")
    void createsDirectoryAndLeavesNoTempFiles(@TempDir Path dir) throws Exception {
        Path target = dir.resolve("data/2026-08-24");

        ExportManifest manifest = exports.export("fleet_daily_rollup", DAY, "vn", target);

        try (var files = Files.list(target)) {
            assertEquals(List.of("fleet_daily_rollup_2026-08-24_vn.manifest.json", "fleet_daily_rollup_2026-08-24_vn.parquet"),
                    files.map(f -> f.getFileName().toString()).sorted().toList());
        }
        assertFalse(manifest.jobRunIds().contains("null"));
    }

    @Test
    @DisplayName("refused while the day is being rebuilt: rows and data_as_of could disagree")
    void refusesWhileRunning(@TempDir Path dir) {
        var run = recorder.start("fleet_daily_rollup", DAY);
        try {
            assertThrows(IllegalStateException.class, () -> exports.export("fleet_daily_rollup", DAY, "vn", dir));
        } finally {
            recorder.fail(run, "test: rebuild abandoned");
        }
    }

    private static List<Map<String, Object>> parquet(String file, String sql) throws Exception {
        try (Connection duck = DriverManager.getConnection("jdbc:duckdb:");
             var statement = duck.prepareStatement(sql)) {
            statement.setString(1, file);
            List<Map<String, Object>> rows = new ArrayList<>();
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                        row.put(rs.getMetaData().getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                }
            }
            return rows;
        }
    }

    private static Map<String, String> types(String file) throws Exception {
        try (Connection duck = DriverManager.getConnection("jdbc:duckdb:"); Statement s = duck.createStatement();
             ResultSet rs = s.executeQuery("DESCRIBE SELECT * FROM read_parquet('" + file.replace("'", "''") + "')")) {
            Map<String, String> types = new LinkedHashMap<>();
            while (rs.next()) {
                types.put(rs.getString("column_name"), rs.getString("column_type"));
            }
            return types;
        }
    }
}
