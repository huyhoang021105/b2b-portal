package com.company.report.integration;

import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.telemetry.adapter.out.PostgresTelemetryRollupRepositoryAdapter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailyRollupService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * J1–J2 reconciliation (decision 006 section 5.1, W3 checklist): for every day and every scope,
 * fleet_daily_rollup.total_vehicles (J1) == telemetry_daily_rollup.vehicles_total (J2), and both tables
 * have the same set of scope_path rows. Runs the real jobs of both tracks in the order of section 5.2:
 * vehicle snapshot → fleet rollup (J1) and telemetry rollup (J2). J2's code is only called, not changed.
 */
@Testcontainers
class FleetTelemetryReconciliationTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final int DAYS = 30;
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(DAYS - 1);

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void runBothTracks() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        BuildVehicleDailySnapshotService snapshotJob = new BuildVehicleDailySnapshotService(
                new PostgresVehicleStateSourceAdapter(jdbc), new PostgresVehicleSnapshotRepositoryAdapter(jdbc),
                recorder, history);
        BuildFleetDailyRollupService fleetRollup =
                new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);
        BuildTelemetryDailyRollupService telemetryRollup =
                new BuildTelemetryDailyRollupService(new PostgresTelemetryRollupRepositoryAdapter(jdbc), recorder);

        MockFleetEvents.loadEvents(jdbc);
        for (int d = 0; d < DAYS; d++) {
            LocalDate day = FIRST_DAY.plusDays(d);
            snapshotJob.build(day);
            fleetRollup.build(day);
            telemetryRollup.buildRollup(day, null);
        }
    }

    @Test
    @DisplayName("decision 006 5.1: no (day, scope) where J1 total_vehicles and J2 vehicles_total differ")
    void totalsAgreeOnEveryScopeAndDay() {
        // The invariant of decision 006 section 5.1, restricted to the window. Must return no row;
        // the FULL JOIN also reports a scope that exists in only one of the two tables.
        List<Map<String, Object>> mismatches = jdbc.queryForList("""
                SELECT snapshot_date, CAST(scope_path AS text) AS scope_path, f.total_vehicles, t.vehicles_total
                FROM rpt.fleet_daily_rollup f
                FULL JOIN rpt.telemetry_daily_rollup t USING (snapshot_date, scope_path)
                WHERE snapshot_date BETWEEN ? AND ?
                  AND f.total_vehicles IS DISTINCT FROM t.vehicles_total
                """, FIRST_DAY, LAST_DAY);

        assertTrue(mismatches.isEmpty(), mismatches::toString);
    }

    @Test
    @DisplayName("both rollups have one row per tenant node per day (7 x 30), so the check above is not vacuous")
    void bothSidesHaveEveryRow() {
        assertEquals(DAYS * 7, jdbc.queryForObject(
                "SELECT count(*) FROM rpt.fleet_daily_rollup WHERE snapshot_date BETWEEN ? AND ?",
                Integer.class, FIRST_DAY, LAST_DAY));
        assertEquals(DAYS * 7, jdbc.queryForObject(
                "SELECT count(*) FROM rpt.telemetry_daily_rollup WHERE snapshot_date BETWEEN ? AND ?",
                Integer.class, FIRST_DAY, LAST_DAY));
        assertTrue(jdbc.queryForObject(
                "SELECT sum(total_vehicles) FROM rpt.fleet_daily_rollup WHERE scope_path = 'vn' AND snapshot_date BETWEEN ? AND ?",
                Integer.class, FIRST_DAY, LAST_DAY) > 0, "vehicles exist, the totals are not all zero");
    }
}
