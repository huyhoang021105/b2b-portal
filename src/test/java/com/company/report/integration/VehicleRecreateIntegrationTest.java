package com.company.report.integration;

import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Plan-w4 T10 on PostgreSQL: vehicles deleted mid-period and re-created with the same id (decision 009,
 * R1–R6), and the cascade rule C1 (a late event for day D needs D..L rebuilt, not only D).
 * <p>
 * Own small dataset on an empty database, no golden events: day 0 is 2026-11-02 and the window is 15 days,
 * so every added_7d/removed_7d checked below has its D-7 baseline. Vehicles, none with a driver:
 * <pre>
 * 9101 cau_giay   deleted D3 10:00                           R1
 * 9102 cau_giay   deleted_at exactly D3 00:00 +07            R2
 * 9103 long_bien  deleted D8 12:00, re-created D11 09:00     R3, R4 (gap of 2 days)
 * 9104 cau_giay   deleted D6 12:00, re-created D8 in quan_1  R5
 * 9105 long_bien  never deleted; late driver event for D5    C1 (cascade)
 * 9106 quan_7     deleted D4 10:00, re-created D4 15:00      R6
 * </pre>
 * Only the cascade test adds an event; the R tests never read vehicle 9105 or a driver column.
 */
@Testcontainers
class VehicleRecreateIntegrationTest {

    private static final LocalDate D0 = LocalDate.of(2026, 11, 2);
    private static final int DAYS = 15;
    private static final LocalDate LAST_DAY = D0.plusDays(DAYS - 1);
    private static final String CAU_GIAY = "vn.xanh_ha_noi.cau_giay";
    private static final String LONG_BIEN = "vn.xanh_ha_noi.long_bien";
    private static final String QUAN_1 = "vn.gsm_sai_gon.quan_1";
    private static final String QUAN_7 = "vn.gsm_sai_gon.quan_7";
    private static final long XANH_HA_NOI_ORG = 11;
    private static final long GSM_SAI_GON_ORG = 12;
    private static final long LONG_BIEN_DRIVER = 5203;
    private static final String ROLLUP_COLUMNS = """
            CAST(snapshot_date AS text) AS snapshot_date, CAST(scope_path AS text) AS scope_path,
            total_vehicles, operational_count, maintenance_count, retired_count,
            assigned_count, unassigned_count, unassigned_over_7d,
            added_1d, removed_1d, added_7d, removed_7d
            """;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static PostgresVehicleSnapshotRepositoryAdapter snapshots;
    private static BuildVehicleDailySnapshotService snapshotJob;
    private static BuildFleetDailyRollupService rollupJob;

    @BeforeAll
    static void buildWindow() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        snapshots = new PostgresVehicleSnapshotRepositoryAdapter(jdbc);
        snapshotJob = new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                snapshots, recorder, history);
        rollupJob = new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);

        vehicleEvent(9101, at(0, "08:00"), CAU_GIAY, XANH_HA_NOI_ORG, null, null);
        vehicleEvent(9102, at(0, "08:00"), CAU_GIAY, XANH_HA_NOI_ORG, null, null);
        vehicleEvent(9103, at(0, "08:00"), LONG_BIEN, XANH_HA_NOI_ORG, null, null);
        vehicleEvent(9104, at(0, "08:00"), CAU_GIAY, XANH_HA_NOI_ORG, null, null);
        vehicleEvent(9105, at(0, "08:00"), LONG_BIEN, XANH_HA_NOI_ORG, null, null);
        vehicleEvent(9106, at(0, "08:00"), QUAN_7, GSM_SAI_GON_ORG, null, null);

        vehicleEvent(9101, at(3, "10:00"), CAU_GIAY, XANH_HA_NOI_ORG, null, at(3, "10:00"));
        vehicleEvent(9102, at(3, "00:00"), CAU_GIAY, XANH_HA_NOI_ORG, null, at(3, "00:00"));
        vehicleEvent(9103, at(8, "12:00"), LONG_BIEN, XANH_HA_NOI_ORG, null, at(8, "12:00"));
        vehicleEvent(9103, at(11, "09:00"), LONG_BIEN, XANH_HA_NOI_ORG, null, null);
        vehicleEvent(9104, at(6, "12:00"), CAU_GIAY, XANH_HA_NOI_ORG, null, at(6, "12:00"));
        vehicleEvent(9104, at(8, "09:00"), QUAN_1, GSM_SAI_GON_ORG, null, null);
        vehicleEvent(9106, at(4, "10:00"), QUAN_7, GSM_SAI_GON_ORG, null, at(4, "10:00"));
        vehicleEvent(9106, at(4, "15:00"), QUAN_7, GSM_SAI_GON_ORG, null, null);

        buildDays(D0, LAST_DAY);
    }

    @Test
    @DisplayName("R1/R2: deleted during D, or exactly at D 00:00 +07, is in D's snapshot and gone from D+1")
    void deletedDuringDayStaysThatDay() {
        LocalDate d3 = D0.plusDays(3);
        LocalDate d4 = D0.plusDays(4);

        assertEquals(List.of(9101L, 9102L, 9103L, 9104L, 9105L, 9106L), vehicleIds(d3));
        assertEquals(List.of(9103L, 9104L, 9105L, 9106L), vehicleIds(d4));
        assertEquals(2, rollup(d4, CAU_GIAY).get("removed_1d"));
        assertEquals(2, rollup(d4, "vn.xanh_ha_noi").get("removed_1d"), "counted again at the ancestor");
        assertEquals(2, rollup(d4, "vn").get("removed_1d"));
    }

    @Test
    @DisplayName("R3: back after a gap, the vehicle is new again and its unassigned streak restarts at 0")
    void recreatedAfterGapIsNew() {
        assertEquals("false|false|8", isNewChangedUnassigned(D0.plusDays(8), 9103));
        assertFalse(vehicleIds(D0.plusDays(9)).contains(9103L));
        assertEquals(1, rollup(D0.plusDays(9), LONG_BIEN).get("removed_1d"));

        assertEquals("true|false|0", isNewChangedUnassigned(D0.plusDays(11), 9103));
        assertEquals("false|false|1", isNewChangedUnassigned(D0.plusDays(12), 9103));
        assertEquals(1, rollup(D0.plusDays(11), LONG_BIEN).get("added_1d"));
    }

    @Test
    @DisplayName("R4: a gap shorter than 7 days is new on the day it returns but not in added_7d/removed_7d")
    void shortGapNotInSevenDayDelta() {
        Map<String, Object> d11 = rollup(D0.plusDays(11), LONG_BIEN);

        assertEquals(0, d11.get("added_7d"), "9103 is in both D-7 and D");
        assertEquals(0, d11.get("removed_7d"));
        assertEquals(1, count("""
                SELECT count(*) FROM rpt.vehicle_daily_snapshot
                WHERE snapshot_date = ? AND is_new AND owning_tenant_path <@ CAST(? AS ltree)
                """, D0.plusDays(11), LONG_BIEN), "is_new still counts it on that day");
    }

    @Test
    @DisplayName("R5: re-created under another tenant is removed from the old node and added to the new one")
    void recreatedUnderOtherTenant() {
        LocalDate d7 = D0.plusDays(7);
        LocalDate d8 = D0.plusDays(8);

        assertEquals(1, rollup(d7, CAU_GIAY).get("removed_1d"));
        assertEquals(1, rollup(d7, "vn").get("removed_1d"));
        assertEquals(1, rollup(d8, QUAN_1).get("added_1d"));
        assertEquals(1, rollup(d8, "vn").get("added_1d"));
        assertEquals(QUAN_1 + "|true", jdbc.queryForObject("""
                SELECT CAST(branch_path AS text) || '|' || CAST(is_new AS text) FROM rpt.vehicle_daily_snapshot
                WHERE snapshot_date = ? AND vehicle_id = 9104
                """, String.class, d8));
    }

    @Test
    @DisplayName("R6: deleted and re-created on the same day looks continuous: not new, streak goes on")
    void deletedAndRecreatedSameDay() {
        assertEquals("false|false|4", isNewChangedUnassigned(D0.plusDays(4), 9106));
        assertEquals(0, rollup(D0.plusDays(5), QUAN_7).get("removed_1d"));
    }

    @Test
    @DisplayName("C1: a late event for D leaves D+1 stale when only D is rebuilt; D..L equals a clean build")
    void lateEventNeedsCascadeToLastDay() {
        LocalDate d5 = D0.plusDays(5);
        LocalDate d6 = D0.plusDays(6);
        assertEquals("false|false|6", isNewChangedUnassigned(d6, 9105));

        vehicleEvent(9105, at(5, "10:00"), LONG_BIEN, XANH_HA_NOI_ORG, LONG_BIEN_DRIVER, null);
        buildDays(d5, d5);
        assertEquals("false|false|0", isNewChangedUnassigned(d5, 9105));
        assertEquals("false|false|6", isNewChangedUnassigned(d6, 9105), "D+1 is stale: only D was rebuilt");

        buildDays(d5, LAST_DAY);
        Map<LocalDate, Object> snapshotsAfterCascade = snapshotsByDay();
        List<Map<String, Object>> rollupsAfterCascade = rollupRows();

        buildDays(D0, LAST_DAY);
        assertEquals("false|false|0", isNewChangedUnassigned(d6, 9105));
        assertEquals(snapshotsByDay(), snapshotsAfterCascade, "vehicle snapshots D0..L");
        assertEquals(rollupRows(), rollupsAfterCascade, "fleet rollups D0..L");
    }

    /** Vehicle snapshot then fleet rollup for each day, ascending (decision 009 C1). */
    private static void buildDays(LocalDate from, LocalDate to) {
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            snapshotJob.build(day);
            rollupJob.build(day);
        }
    }

    /** {@code dayOffset} days after D0 at {@code time} in +07, as an ISO offset date-time. */
    private static String at(int dayOffset, String time) {
        return D0.plusDays(dayOffset) + "T" + time + ":00+07:00";
    }

    private static void vehicleEvent(long vehicleId, String occurredAt, String tenantPath, long organizationId,
                                     Long driverId, String deletedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("vehicle_id", vehicleId);
        payload.put("vin", "RLLV" + String.format("%013d", vehicleId));
        payload.put("organization_id", organizationId);
        payload.put("status", "OPERATIONAL");
        payload.put("lock_state", "UNLOCKED");
        payload.put("sync_status", "LINKED");
        payload.put("driver_id", driverId);
        payload.put("deleted_at", deletedAt);
        JsonNode event = MockFleetEvents.JSON.createObjectNode()
                .put("event_id", UUID.randomUUID().toString())
                .put("occurred_at", occurredAt)
                .put("event_type", "vehicle.state.changed")
                .put("tenant_path", tenantPath)
                .set("payload", MockFleetEvents.JSON.valueToTree(payload));
        MockFleetEvents.insertEvent(jdbc, event);
    }

    private static List<Long> vehicleIds(LocalDate day) {
        return jdbc.queryForList(
                "SELECT vehicle_id FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? ORDER BY vehicle_id",
                Long.class, day);
    }

    private static String isNewChangedUnassigned(LocalDate day, long vehicleId) {
        return jdbc.queryForObject("""
                SELECT CAST(is_new AS text) || '|' || CAST(status_changed AS text) || '|' || CAST(unassigned_days AS text)
                FROM rpt.vehicle_daily_snapshot WHERE snapshot_date = ? AND vehicle_id = ?
                """, String.class, day, vehicleId);
    }

    private static Map<String, Object> rollup(LocalDate day, String scopePath) {
        return jdbc.queryForMap("SELECT " + ROLLUP_COLUMNS
                + " FROM rpt.fleet_daily_rollup WHERE snapshot_date = ? AND scope_path = CAST(? AS ltree)", day, scopePath);
    }

    /** Business columns only: run IDs and timestamps change on every rebuild by design. */
    private static List<Map<String, Object>> rollupRows() {
        return jdbc.queryForList("SELECT " + ROLLUP_COLUMNS
                + " FROM rpt.fleet_daily_rollup WHERE snapshot_date BETWEEN ? AND ? ORDER BY snapshot_date, scope_path",
                D0, LAST_DAY);
    }

    private static Map<LocalDate, Object> snapshotsByDay() {
        Map<LocalDate, Object> byDay = new LinkedHashMap<>();
        for (LocalDate day = D0; !day.isAfter(LAST_DAY); day = day.plusDays(1)) {
            byDay.put(day, snapshots.findByDate(day));
        }
        return byDay;
    }

    private static int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
