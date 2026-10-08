package com.company.report.integration;

import com.company.report.errorcase.adapter.out.PostgresRequestHourlyRollupRepositoryAdapter;
import com.company.report.errorcase.application.usecase.RequestHourlyRollupService;
import com.company.report.shared.adapter.out.PostgresJobRunRecorder;
import com.company.report.telemetry.adapter.out.PostgresTelemetryRollupRepositoryAdapter;
import com.company.report.telemetry.adapter.out.PostgresTelemetrySnapshotRepositoryAdapter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailyRollupService;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailySnapshotService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class J2DatabaseReplayTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_replay").withUsername("b2b_portal").withPassword("test")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    @Test
    void threeExecutionsKeepEveryBusinessGrainAndMetricUnchanged() {
        JdbcTemplate jdbc = MockFleetEvents.migrate(POSTGRES);
        LocalDate day = LocalDate.of(2026, 9, 22);
        Instant hour = Instant.parse("2026-09-21T19:00:00Z"); // 02:00 +07 on D
        for (int i = 0; i < 5; i++) {
            jdbc.update("""
                    INSERT INTO ops.request_log (occurred_at, country_code, tenant_path, request_id,
                        http_method, route_template, http_status, duration_ms, outcome, component)
                    VALUES (?::timestamptz, 'vn', 'vn', ?::uuid, 'GET', '/vehicles/{id}', ?, ?, ?, 'fleet')
                    """, hour.plusSeconds(i == 4 ? 3600 : i).toString(), UUID.randomUUID().toString(), i < 2 ? 200 : 500,
                    new int[]{10, 20, 30, 50, 99}[i], i < 2 ? "SUCCESS" : i == 2 ? "SERVER_ERROR" : "TIMEOUT");
        }
        for (String[] grain : List.of(new String[]{"auth", "/vehicles/{id}", "NONE"},
                new String[]{"fleet", "/drivers/{id}", "NONE"}, new String[]{"fleet", "/vehicles/{id}", "INFRA"})) {
            jdbc.update("""
                    INSERT INTO ops.request_log (occurred_at, country_code, tenant_path, request_id,
                        http_method, route_template, http_status, duration_ms, outcome, component, error_category)
                    VALUES (?::timestamptz, 'vn', 'vn', ?::uuid, 'GET', ?, 200, 10, 'SUCCESS', ?, ?)
                    """, hour.toString(), UUID.randomUUID().toString(), grain[1], grain[0], grain[2].equals("NONE") ? null : grain[2]);
        }
        for (long vehicle : List.of(1001L, 1002L)) {
            jdbc.update("""
                    INSERT INTO rpt.vehicle_daily_snapshot (snapshot_date, vehicle_id, country_code,
                        owning_tenant_path, vin, status, has_active_driver, unassigned_days, is_new,
                        status_changed, owning_tenant_id)
                    SELECT ?::date, ?, 'vn', tenant_path, 'VIN-' || ?, 'OPERATIONAL', false, 0, false, false, tenant_id
                    FROM rpt.dim_tenant WHERE tenant_path = 'vn.xanh_ha_noi.cau_giay'
                    """, day.toString(), vehicle, vehicle);
        }
        // Both source versions arrive before the first build: only the selected daily result is materialized.
        for (int revision = 1; revision <= 2; revision++) {
            jdbc.update("""
                    INSERT INTO ops.ingest_event (event_id, occurred_at, event_type, tenant_path, payload, created_at)
                    VALUES (?::uuid, '2026-09-22T23:59:00+07'::timestamptz, 'telemetry.ping',
                        'vn.xanh_ha_noi.cau_giay', ?::jsonb, ('2026-09-23T01:00:00+07'::timestamptz + (? * interval '1 second')))
                    """, UUID.randomUUID().toString(), """
                    {"vehicle_id":1001,"revision":%d,"odometer":15000,"soh":%d,"cell_temp_max":60,"data_status":"COMPLETE"}
                    """.formatted(revision, revision == 1 ? 90 : 70), revision);
        }
        var recorder = new PostgresJobRunRecorder(jdbc);
        var request = new RequestHourlyRollupService(new PostgresRequestHourlyRollupRepositoryAdapter(jdbc), recorder);
        var snapshots = new BuildTelemetryDailySnapshotService(new PostgresTelemetrySnapshotRepositoryAdapter(jdbc), recorder);
        var rollups = new BuildTelemetryDailyRollupService(new PostgresTelemetryRollupRepositoryAdapter(jdbc), recorder);
        // Execution metadata may change; compare every grain and business metric, not IDs/timestamps/run IDs.
        List<Map<String, Object>> expectedRequests = null, expectedSnapshots = null, expectedRollups = null;
        for (int run = 0; run < 3; run++) {
            assertEquals(4, request.aggregateHourlyRollup(hour, hour.plusSeconds(3600)));
            assertEquals(run == 0 ? 1 : 0, snapshots.buildSnapshot(day));
            assertEquals(7, rollups.buildRollup(day));
            var requests = jdbc.queryForList("""
                    SELECT bucket_hour, component, route_template, error_category, total_requests, error_count,
                        error_rate, client_error_4xx, server_error_5xx, timeout_count,
                        p50_duration_ms, p95_duration_ms, p99_duration_ms FROM rpt.request_hourly_rollup
                    ORDER BY bucket_hour, component, route_template, error_category
                    """);
            var snapshotRows = jdbc.queryForList("""
                    SELECT snapshot_date, vehicle_id, revision, owning_tenant_path::text, odo_end_km,
                        soh_pct_last, cell_temp_max_c, data_status, silent_hours FROM rpt.telemetry_daily_snapshot
                    ORDER BY snapshot_date, vehicle_id, revision
                    """);
            var rollupRows = jdbc.queryForList("""
                    SELECT snapshot_date, scope_path::text, vehicles_total, vehicles_reporting, vehicles_silent,
                        reporting_rate, avg_soh_pct, vehicles_soh_below_80, vehicles_temp_alert
                    FROM rpt.telemetry_daily_rollup ORDER BY snapshot_date, scope_path
                    """);
            if (run == 0) {
                expectedRequests = requests; expectedSnapshots = snapshotRows; expectedRollups = rollupRows;
                var metric = requests.stream().filter(r -> r.get("component").equals("fleet")
                        && r.get("route_template").equals("/vehicles/{id}") && r.get("error_category").equals("NONE")).findFirst().orElseThrow();
                assertEquals(4, metric.get("total_requests"));
                assertEquals(2, metric.get("error_count"));
                assertEquals(new BigDecimal("50.00"), metric.get("error_rate"));
                assertEquals(25, metric.get("p50_duration_ms"));
                assertEquals(47, metric.get("p95_duration_ms"));
                assertEquals(49, metric.get("p99_duration_ms"));
                var root = rollupRows.stream().filter(r -> r.get("scope_path").equals("vn")).findFirst().orElseThrow();
                assertEquals(2, root.get("vehicles_total"));
                assertEquals(1, root.get("vehicles_reporting"));
                assertEquals(1, root.get("vehicles_silent"));
                assertEquals(new BigDecimal("0.50"), root.get("reporting_rate"));
                assertEquals(new BigDecimal("70.00"), root.get("avg_soh_pct"));
                assertEquals(1, root.get("vehicles_soh_below_80"));
                assertEquals(1, root.get("vehicles_temp_alert"));
                assertEquals(List.of(1), snapshotRows.stream().map(r -> r.get("revision")).toList());
                assertEquals(List.of(new BigDecimal("70.00")),
                        snapshotRows.stream().map(r -> r.get("soh_pct_last")).toList());
                assertTrue(snapshotRows.stream().allMatch(r -> day.equals(((java.sql.Date) r.get("snapshot_date")).toLocalDate())
                        && r.get("vehicle_id").equals(1001L) && r.get("data_status").equals("COMPLETE")));
            }
            assertEquals(expectedRequests, requests);
            assertEquals(expectedSnapshots, snapshotRows);
            assertEquals(expectedRollups, rollupRows);
        }
        assertEquals(9, jdbc.queryForObject("SELECT count(*) FROM ops.job_run_log WHERE status = 'SUCCESS'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM rpt.request_hourly_rollup r LEFT JOIN ops.job_run_log l ON l.run_id=r.job_run_id WHERE l.status IS DISTINCT FROM 'SUCCESS' OR l.job_name <> 'request_hourly_rollup'", Integer.class));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM ops.ingest_event", Integer.class));
        assertEquals(8, jdbc.queryForObject("SELECT count(*) FROM ops.request_log", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM rpt.telemetry_daily_snapshot WHERE snapshot_date = ?", Integer.class, day.plusDays(1)));
    }
}
