package com.company.report.integration;

import com.company.report.fleet.adapter.out.FleetTrendViewRefresher;
import com.company.report.fleet.adapter.out.MaterializedFleetTrendQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupQueryAdapter;
import com.company.report.fleet.adapter.out.PostgresFleetDailyRollupWriterAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleSnapshotRepositoryAdapter;
import com.company.report.fleet.adapter.out.PostgresVehicleStateSourceAdapter;
import com.company.report.fleet.application.usecase.BuildFleetDailyRollupService;
import com.company.report.fleet.application.usecase.BuildVehicleDailySnapshotService;
import com.company.report.fleet.domain.FleetDailyRollup;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.AsyncDatasetChangeDispatcher;
import com.company.report.shared.adapter.out.DatasetChangeNotifyingRecorder;
import com.company.report.shared.adapter.out.PostgresJobRunHistoryAdapter;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.shared.application.JobNames;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * fleet-trend from rpt.mv_fleet_trend (V23) on PostgreSQL: same rows as the table (config C = config A), served
 * only while the last refresh started after the last rollup run ended, otherwise read from the table so a
 * rebuild is never hidden behind an old view. Three golden days are built; tests run in order on one DB.
 */
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FleetTrendViewIntegrationTest {

    private static final LocalDate FROM = LocalDate.of(2026, 8, 24);
    private static final LocalDate TO = LocalDate.of(2026, 8, 26);
    private static final List<String> SCOPES = List.of("vn", "vn.xanh_ha_noi", "vn.xanh_ha_noi.cau_giay",
            "vn.gsm_sai_gon.quan_1");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static PostgresJobRunRecorder recorder;
    private static PostgresFleetDailyRollupQueryAdapter table;
    private static MaterializedFleetTrendQueryAdapter view;
    private static FleetTrendViewRefresher refresher;

    @BeforeAll
    static void buildDays() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        MockFleetEvents.loadEvents(jdbc);
        var snapshots = new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history);
        var rollups = new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);
        for (LocalDate day = FROM; !day.isAfter(TO); day = day.plusDays(1)) {
            snapshots.build(day);
            rollups.build(day);
        }
        table = new PostgresFleetDailyRollupQueryAdapter(jdbc, 5);
        view = new MaterializedFleetTrendQueryAdapter(table, jdbc, 5);
        refresher = new FleetTrendViewRefresher(jdbc, recorder);
    }

    @Test
    @Order(1)
    @DisplayName("never refreshed since the last rollup: not fresh, trend read from the table")
    void staleBeforeFirstRefresh() {
        assertFalse(view.viewIsFresh());
        assertEquals(table.findTrend(ScopePath.parse("vn"), FROM, TO), view.findTrend(ScopePath.parse("vn"), FROM, TO));
    }

    @Test
    @Order(2)
    @DisplayName("after a refresh: fresh, and the view gives exactly the table's rows for every scope and range")
    void viewEqualsTable() {
        refresher.datasetChanged(JobNames.FLEET_DAILY_ROLLUP, TO);

        assertTrue(view.viewIsFresh());
        for (String scope : SCOPES) {
            ScopePath path = ScopePath.parse(scope);
            assertEquals(table.findTrend(path, FROM, TO), view.findTrend(path, FROM, TO), scope);
            assertEquals(table.findTrend(path, TO, TO), view.findTrend(path, TO, TO), scope + " one day");
        }
        assertEquals(List.of(), view.findTrend(ScopePath.parse("vn.nowhere"), FROM, TO));
    }

    @Test
    @Order(3)
    @DisplayName("while fresh the view is what is read (a change written outside any job is not seen)")
    void freshViewIsRead() {
        jdbc.update("UPDATE rpt.fleet_daily_rollup SET removed_1d = 99 WHERE snapshot_date = ? AND scope_path = 'vn'",
                TO);

        List<FleetDailyRollup> rows = view.findTrend(ScopePath.parse("vn"), TO, TO);

        assertEquals(1, rows.size());
        assertTrue(rows.get(0).removed1d() == null || rows.get(0).removed1d() != 99, "served from the view");
    }

    @Test
    @Order(4)
    @DisplayName("a rollup run after the refresh makes the view stale: the table answers with the new value")
    void rebuildFallsBackToTable() {
        recorder.succeed(recorder.start(JobNames.FLEET_DAILY_ROLLUP, TO), 7);

        assertFalse(view.viewIsFresh());
        assertEquals(99, view.findTrend(ScopePath.parse("vn"), TO, TO).get(0).removed1d());
    }

    @Test
    @Order(5)
    @DisplayName("a running rollup also counts as stale; a refresh after it ends serves the view again")
    void runningRollupIsStale() {
        refresher.datasetChanged(JobNames.FLEET_DAILY_ROLLUP, TO);
        assertTrue(view.viewIsFresh());

        var run = recorder.start(JobNames.FLEET_DAILY_ROLLUP, TO);
        assertFalse(view.viewIsFresh(), "rows may be half written");
        recorder.succeed(run, 7);
        refresher.datasetChanged(JobNames.FLEET_DAILY_ROLLUP, TO);

        assertTrue(view.viewIsFresh());
        assertEquals(99, view.findTrend(ScopePath.parse("vn"), TO, TO).get(0).removed1d());
    }

    @Test
    @Order(6)
    @DisplayName("other jobs neither refresh the view nor make it stale; each refresh is logged as a job run")
    void otherJobsAreIgnored() {
        Integer before = refreshes();
        refresher.datasetChanged(JobNames.FLEET_VEHICLE_SNAPSHOT, TO);
        recorder.succeed(recorder.start(JobNames.ORG_DAILY_SNAPSHOT, TO), 1);

        assertEquals(before, refreshes());
        assertTrue(view.viewIsFresh());
        assertTrue(before >= 2);
    }

    @Test
    @Order(7)
    @DisplayName("rollup committed inside an outer transaction (backfill path): the view is refreshed after commit")
    void refreshAfterOuterTransaction() {
        AsyncDatasetChangeDispatcher dispatcher =
                new AsyncDatasetChangeDispatcher(List.of(refresher), Executors.newSingleThreadExecutor());
        DatasetChangeNotifyingRecorder jobRecorder =
                new DatasetChangeNotifyingRecorder(recorder, dispatcher::datasetChanged, Set.of(JobNames.FLEET_DAILY_ROLLUP));

        new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())).executeWithoutResult(tx -> {
            UUID run = jobRecorder.start(JobNames.FLEET_DAILY_ROLLUP, TO);
            jdbc.update("UPDATE rpt.fleet_daily_rollup SET removed_1d = 55 WHERE snapshot_date = ? "
                    + "AND scope_path = 'vn'", TO);
            jobRecorder.succeed(run, 7);
        });
        dispatcher.close();

        assertTrue(view.viewIsFresh());
        assertEquals(55, jdbc.queryForObject("SELECT removed_1d FROM rpt.mv_fleet_trend WHERE snapshot_date = ? "
                + "AND scope_path = 'vn'", Integer.class, TO), "the refresh committed, not only its log row");
    }

    private static Integer refreshes() {
        return jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE job_name = ? AND status = 'SUCCESS'",
                Integer.class, FleetTrendViewRefresher.JOB_NAME);
    }
}
