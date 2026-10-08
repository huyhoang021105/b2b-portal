package com.company.report.integration;

import com.company.report.alerting.adapter.out.PostgresAlertStore;
import com.company.report.alerting.adapter.out.PostgresJobRunLogReader;
import com.company.report.alerting.adapter.out.PostgresRollupMetricsReader;
import com.company.report.alerting.application.usecase.AlertEvaluationService;
import com.company.report.alerting.application.usecase.AlertEvaluationService.Summary;
import com.company.report.alerting.application.usecase.AlertService;
import com.company.report.alerting.application.usecase.FreshnessService;
import com.company.report.alerting.domain.FreshnessPolicy;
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
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two alert tests of sổ tay tuần 6, on the golden 30 days with both tracks' rollups built for real:
 * normal data raises no alert, and an incident (10 vehicles of one region deleted at once) fires the rule
 * that should, and only that one. Ordered: the incident adds days after the window.
 */
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AlertEvaluationIntegrationTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 8, 24);
    private static final int DAYS = 30;
    private static final LocalDate LAST_DAY = FIRST_DAY.plusDays(DAYS - 1);
    private static final int SCOPES = 7;
    private static final int DATA_RULES = 3;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static BuildVehicleDailySnapshotService snapshotJob;
    private static BuildFleetDailyRollupService fleetRollup;
    private static BuildTelemetryDailyRollupService telemetryRollup;
    private static AlertEvaluationService evaluation;

    @BeforeAll
    static void buildGoldenWindow() throws Exception {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        PostgresJobRunRecorder recorder = new PostgresJobRunRecorder(jdbc);
        PostgresJobRunHistoryAdapter history = new PostgresJobRunHistoryAdapter(jdbc);
        snapshotJob = new BuildVehicleDailySnapshotService(new PostgresVehicleStateSourceAdapter(jdbc),
                new PostgresVehicleSnapshotRepositoryAdapter(jdbc), recorder, history);
        fleetRollup = new BuildFleetDailyRollupService(new PostgresFleetDailyRollupWriterAdapter(jdbc), recorder, history);
        telemetryRollup = new BuildTelemetryDailyRollupService(new PostgresTelemetryRollupRepositoryAdapter(jdbc), recorder);

        FreshnessService freshness = new FreshnessService(new PostgresJobRunLogReader(jdbc),
                new FreshnessPolicy(HCM, LocalTime.of(2, 0), Duration.ofMinutes(30), Duration.ofHours(2)),
                List.of("report_write_pipeline"), Clock.system(HCM));
        evaluation = new AlertEvaluationService(new AlertService(new PostgresAlertStore(jdbc)),
                new PostgresRollupMetricsReader(jdbc), freshness, HCM, "report_write_pipeline");

        MockFleetEvents.loadEvents(jdbc);
        buildDays(FIRST_DAY, LAST_DAY);
    }

    @Test
    @Order(1)
    @DisplayName("normal data: every rule judges every scope of the 30 golden days, and no alert fires")
    void normalDataRaisesNoAlert() {
        Summary summary = evaluation.evaluateDays(FIRST_DAY, LAST_DAY);

        assertEquals(new Summary(DAYS * SCOPES * DATA_RULES, 0, 0), summary);
        assertEquals(0, count("SELECT count(*) FROM ops.alert"));
        assertEquals(SCOPES * DATA_RULES, count("SELECT count(*) FROM ops.alert_state"));
        assertEquals(new Summary(0, 0, 0), evaluation.evaluateDays(FIRST_DAY, LAST_DAY), "re-run changes nothing");
    }

    @Test
    @Order(2)
    @DisplayName("10 vehicles of Xanh Ha Noi deleted on 23/09: D2 fires for the region and the country, D1/D3 stay quiet")
    void massDeletionFiresRemovedSpike() {
        LocalDate deletionDay = LAST_DAY.plusDays(1);
        deleteVehicles("vn.xanh_ha_noi", 10, deletionDay);
        buildDays(deletionDay, deletionDay.plusDays(1));   // deleted during D: gone from D+1 (decision 009 R1)

        Summary summary = evaluation.evaluateDays(deletionDay, deletionDay.plusDays(1));

        Set<String> open = jdbc.queryForList("SELECT rule_id || ' ' || scope_key FROM ops.alert WHERE status = 'OPEN'",
                String.class).stream().collect(Collectors.toSet());
        assertTrue(open.contains("D2_REMOVED_SPIKE vn.xanh_ha_noi"), open::toString);
        assertTrue(open.contains("D2_REMOVED_SPIKE vn"), open::toString);
        assertTrue(open.stream().allMatch(a -> a.startsWith("D2_REMOVED_SPIKE vn.xanh_ha_noi") || a.equals("D2_REMOVED_SPIKE vn")),
                "only D2, only on the deleting region and its ancestors: " + open);
        assertEquals(open.size(), summary.fired());
        assertEquals(1, count("""
                SELECT count(*) FROM ops.alert
                WHERE rule_id = 'D2_REMOVED_SPIKE' AND scope_key = 'vn' AND detail LIKE 'removed_1d=10 %'
                  AND runbook = 'docs/runbooks/D2_REMOVED_SPIKE.md'
                """));
    }

    private static void buildDays(LocalDate from, LocalDate to) {
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            snapshotJob.build(day);
            fleetRollup.build(day);
            telemetryRollup.buildRollup(day, null);
        }
    }

    /** Re-sends the last event of {@code n} vehicles under {@code scope} with deleted_at at 10:00 of {@code day}. */
    private static void deleteVehicles(String scope, int n, LocalDate day) {
        String at = day + "T10:00:00+07:00";
        jdbc.update("""
                INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload)
                SELECT gen_random_uuid(), CAST(? AS timestamptz), 'vehicle.state.changed', e.tenant_path,
                       jsonb_set(e.payload, '{deleted_at}', to_jsonb(CAST(? AS text)))
                FROM (SELECT DISTINCT ON (CAST(payload->>'vehicle_id' AS bigint)) tenant_path, payload
                      FROM ops.ingest_event
                      WHERE event_type = 'vehicle.state.changed'
                        AND CAST(payload->>'vehicle_id' AS bigint) IN (
                            SELECT vehicle_id FROM rpt.vehicle_daily_snapshot
                            WHERE snapshot_date = ? AND owning_tenant_path <@ CAST(? AS ltree)
                            ORDER BY vehicle_id LIMIT ?)
                      ORDER BY CAST(payload->>'vehicle_id' AS bigint), occurred_at DESC, event_id DESC) e
                """, at, at, LAST_DAY, scope, n);
    }

    private static int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }
}
