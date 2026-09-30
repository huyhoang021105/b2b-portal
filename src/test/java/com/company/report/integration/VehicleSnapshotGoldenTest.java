package com.company.report.integration;

import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.domain.VehicleDailySnapshot;
import com.company.report.fleet.domain.VehicleState;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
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
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Golden test of the vehicle snapshot job (decision 008, Phase 3): loads the mock event stream into
 * ops.ingest_event, builds all 30 days in order, and compares every row with
 * client-generator/ground_truth_vehicle_snapshot.csv.
 * <p>
 * Fixture: python3 client-generator/fleet_generator.py --events-out src/test/resources/fleet/events-seed42.jsonl
 * <p>
 * The window is 2026-08-24..2026-09-22 and is never modified after @BeforeAll. Tests that add events or
 * runs use days after the window (each its own day), so they do not depend on run order.
 */
@Testcontainers
class VehicleSnapshotGoldenTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final int DAYS = 30;
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(DAYS - 1);
    private static final Path ANSWER = Path.of("client-generator/ground_truth_vehicle_snapshot.csv");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres");

    private static JdbcTemplate jdbc;
    private static PostgresVehicleStateSourceAdapter stateSource;
    private static PostgresVehicleSnapshotRepositoryAdapter snapshots;
    private static BuildVehicleDailySnapshotService job;

    @BeforeAll
    static void loadEventsAndBuildWindow() throws Exception {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        stateSource = new PostgresVehicleStateSourceAdapter(jdbc);
        snapshots = new PostgresVehicleSnapshotRepositoryAdapter(jdbc);
        job = new BuildVehicleDailySnapshotService(stateSource, snapshots,
                new PostgresJobRunRecorder(jdbc), new PostgresJobRunHistoryAdapter(jdbc));

        try (var in = VehicleSnapshotGoldenTest.class.getResourceAsStream("/fleet/events-seed42.jsonl");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                insertEvent(JSON.readTree(line));   // re-sent duplicates are skipped like ingest does
            }
        }
        for (int d = 0; d < DAYS; d++) {
            job.build(FIRST_DAY.plusDays(d));
        }
    }

    @Test
    @DisplayName("30 days: every snapshot row equals ground_truth_vehicle_snapshot.csv")
    void matchesGroundTruthRowByRow() throws Exception {
        List<String> expected = new ArrayList<>(Files.readAllLines(ANSWER));
        String header = expected.remove(0);
        List<String> actual = jdbc.query("""
                SELECT CAST(snapshot_date AS text), CAST(vehicle_id AS text), CAST(owning_tenant_path AS text),
                       status, CAST(driver_id AS text), CAST(unassigned_days AS text), CAST(is_new AS text),
                       CAST(status_changed AS text), CAST(branch_path AS text), CAST(has_active_driver AS text),
                       CAST(organization_id AS text)
                FROM rpt.vehicle_daily_snapshot
                WHERE snapshot_date BETWEEN ? AND ?
                ORDER BY snapshot_date, vehicle_id
                """, (rs, i) -> {
            List<String> cells = new ArrayList<>();
            for (int c = 1; c <= 11; c++) {
                String v = rs.getString(c);
                cells.add(v == null ? "" : v);   // empty CSV cell = NULL
            }
            return String.join(",", cells);
        }, FIRST_DAY, LAST_DAY);

        assertEquals(expected.size(), actual.size(), "row count");
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i), actual.get(i), "row " + (i + 1) + " (" + header + ")");
        }
    }

    @Test
    @DisplayName("enriched columns come from the reference data and every day has a SUCCESS run")
    void enrichedColumnsAndJobLog() {
        assertEquals(0, count("""
                SELECT count(*) FROM rpt.vehicle_daily_snapshot s
                LEFT JOIN rpt.dim_tenant t ON t.tenant_id = s.owning_tenant_id
                WHERE s.snapshot_date BETWEEN ? AND ?
                  AND ((s.driver_id IS NOT NULL AND s.driver_display IS NULL)
                    OR s.org_display_name IS NULL
                    OR t.tenant_path IS DISTINCT FROM s.owning_tenant_path
                    OR s.job_run_id IS NULL
                    OR s.vin NOT LIKE 'RLLV%')
                """, FIRST_DAY, LAST_DAY), "driver/org names, tenant id, lineage, vin");
        assertEquals(DAYS, count("""
                SELECT count(DISTINCT target_date) FROM ops.job_run_log
                WHERE job_name = 'fleet_vehicle_snapshot' AND status = 'SUCCESS' AND target_date BETWEEN ? AND ?
                """, FIRST_DAY, LAST_DAY));
    }

    @Test
    @DisplayName("re-running a day inside the window gives the same rows")
    void rerunIsIdempotent() {
        LocalDate day = LocalDate.of(2026, 9, 10);
        List<VehicleDailySnapshot> before = snapshots.findByDate(day);

        job.build(day);

        assertEquals(before, snapshots.findByDate(day));
    }

    @Test
    @DisplayName("re-run picks up a late event; an event with an unknown status is ignored")
    void lateEventAndUnknownStatus() {
        LocalDate day = LAST_DAY.plusDays(1);   // 2026-09-23, D-1 is the last window day
        insertVehicleEvent("2026-09-23T08:00:00+07:00", "vn.gsm_sai_gon.quan_1", 9001, "OPERATIONAL");
        int firstRun = job.build(day);
        assertEquals("OPERATIONAL|true", statusAndIsNew(day, 9001));

        insertVehicleEvent("2026-09-23T12:00:00+07:00", "vn.gsm_sai_gon.quan_1", 9001, "MAINTENANCE");
        insertVehicleEvent("2026-09-23T13:00:00+07:00", "vn.gsm_sai_gon.quan_1", 9001, "SCRAPPED");
        int secondRun = job.build(day);

        assertEquals("MAINTENANCE|true", statusAndIsNew(day, 9001));
        assertEquals(firstRun, secondRun, "same vehicles, no duplicate row");
        assertEquals("vn.gsm_sai_gon.quan_1", jdbc.queryForObject(
                "SELECT CAST(branch_path AS text) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? AND vehicle_id = 9001",
                String.class, day));
    }

    @Test
    @DisplayName("earlier runs but no D-1: the job fails and says which day is missing")
    void missingPreviousDayFails() {
        LocalDate day = LocalDate.of(2026, 9, 26);   // 2026-09-25 is never built

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> job.build(day));

        assertTrue(e.getMessage().startsWith("missing snapshot for 2026-09-25"));
        assertEquals("FAILED", jdbc.queryForObject(
                "SELECT status FROM ops.job_run_log WHERE job_name = 'fleet_vehicle_snapshot' AND target_date = ?",
                String.class, day));
        assertEquals(0, count("SELECT count(*) FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ?", day));
    }

    @Test
    @DisplayName("a vehicle on a tenant missing from dim_tenant fails the read, naming the vehicle")
    void unknownTenantFails() {
        insertVehicleEvent("2026-09-28T09:00:00+07:00", "vn.khong_ton_tai", 9002, "OPERATIONAL");

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> stateSource.statesAt(LocalDate.of(2026, 9, 28)));

        assertTrue(e.getMessage().contains("vehicle 9002"));
    }

    @Test
    @DisplayName("replaceDay drops vehicles missing from the new run and keeps the old day if the write fails")
    void replaceDayIsAtomic() {
        LocalDate day = LocalDate.of(2030, 1, 1);
        List<VehicleDailySnapshot> two = snapshots.findByDate(LAST_DAY).subList(0, 2).stream()
                .map(r -> new VehicleDailySnapshot(day, r.state(), r.unassignedDays(), r.isNew(), r.statusChanged()))
                .toList();

        snapshots.replaceDay(day, two, UUID.randomUUID());
        snapshots.replaceDay(day, two.subList(0, 1), UUID.randomUUID());
        assertEquals(1, snapshots.findByDate(day).size());

        VehicleState s = two.get(1).state();
        VehicleState badLockState = new VehicleState(s.vehicleId(), s.countryCode(), s.organizationId(),
                s.owningTenantId(), s.owningTenantPath(), s.branchPath(), s.vin(), s.licensePlate(), s.modelCode(),
                s.orgDisplayName(), s.status(), s.statusReason(), "BROKEN", s.syncStatus(), s.driverId(),
                s.driverDisplay());
        List<VehicleDailySnapshot> failing = List.of(two.get(0),
                new VehicleDailySnapshot(day, badLockState, two.get(1).unassignedDays(), false, false));
        assertThrows(RuntimeException.class, () -> snapshots.replaceDay(day, failing, UUID.randomUUID()));
        assertEquals(1, snapshots.findByDate(day).size(), "rolled back: the old day is still there");
    }

    private static void insertEvent(JsonNode e) {
        jdbc.update("""
                INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload)
                VALUES (CAST(? AS uuid), CAST(? AS timestamptz), ?, CAST(? AS ltree), CAST(? AS jsonb))
                ON CONFLICT (event_id) DO NOTHING
                """, e.get("event_id").asText(), e.get("occurred_at").asText(), e.get("event_type").asText(),
                e.get("tenant_path").asText(), e.get("payload").toString());
    }

    private static void insertVehicleEvent(String occurredAt, String tenantPath, long vehicleId, String status) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("vehicle_id", vehicleId);
        payload.put("vin", "RLLV" + String.format("%013d", vehicleId));
        payload.put("organization_id", 12);
        payload.put("status", status);
        payload.put("lock_state", "UNLOCKED");
        payload.put("sync_status", "LINKED");
        payload.put("driver_id", null);
        payload.put("deleted_at", null);
        JsonNode event = JSON.createObjectNode()
                .put("event_id", UUID.randomUUID().toString())
                .put("occurred_at", occurredAt)
                .put("event_type", "vehicle.state.changed")
                .put("tenant_path", tenantPath)
                .set("payload", JSON.valueToTree(payload));
        insertEvent(event);
    }

    private static String statusAndIsNew(LocalDate day, long vehicleId) {
        return jdbc.queryForObject("""
                SELECT status || '|' || CAST(is_new AS text) FROM rpt.vehicle_daily_snapshot
                WHERE snapshot_date = ? AND vehicle_id = ?
                """, String.class, day, vehicleId);
    }

    private static int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
