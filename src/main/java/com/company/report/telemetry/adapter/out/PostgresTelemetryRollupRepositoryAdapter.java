package com.company.report.telemetry.adapter.out;

import com.company.report.shared.Ratio;
import com.company.report.shared.adapter.out.PostgresDatasetRevisionWriter;
import com.company.report.telemetry.application.usecase.BuildTelemetryDailyRollupService;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.company.report.shared.ScopePath;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.telemetry.application.port.TelemetryRepositoryPort;
import com.company.report.telemetry.domain.TelemetryDailyRollup;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class PostgresTelemetryRollupRepositoryAdapter implements TelemetryRepositoryPort {

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transaction;

    private static final RowMapper<TelemetryDailyRollup> ROW_MAPPER = (rs, rowNum) -> {
        long id = rs.getLong("id");
        Date date = rs.getDate("snapshot_date");
        String path = rs.getString("scope_path");
        int total = rs.getInt("vehicles_total");
        int reporting = rs.getInt("vehicles_reporting");
        int silent = rs.getInt("vehicles_silent");
        BigDecimal rateBd = rs.getBigDecimal("reporting_rate");
        Ratio rate = rateBd != null ? new Ratio(rateBd) : null;
        Double avgSoh = rs.getObject("avg_soh_pct") != null ? rs.getDouble("avg_soh_pct") : null;
        int sohAlerts = rs.getInt("vehicles_soh_below_80");
        int tempAlerts = rs.getInt("vehicles_temp_alert");
        String jobRunIdStr = rs.getString("job_run_id");
        UUID jobRunId = jobRunIdStr != null ? UUID.fromString(jobRunIdStr) : null;

        return new TelemetryDailyRollup(
                String.valueOf(id),
                date.toLocalDate(),
                ScopePath.parse(path != null ? path : "vn"),
                total,
                reporting,
                silent,
                rate,
                avgSoh,
                sohAlerts,
                tempAlerts,
                jobRunId
        );
    };

    public PostgresTelemetryRollupRepositoryAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbcTemplate.getDataSource()));
    }

    @Override public java.util.Map<String,Object> executionMetadata(LocalDate date) {
        var rows = jdbcTemplate.queryForList("SELECT (metadata - 'operation_id' - 'checkpoint_id')::text FROM ops.job_run_log WHERE job_name = 'telemetry_daily_snapshot' "
                + "AND target_date = ? AND status = 'SUCCESS' AND metadata IS NOT NULL ORDER BY started_at DESC, run_id DESC LIMIT 1",String.class,date);
        if (rows.isEmpty()) return java.util.Map.of();
        try { return new com.fasterxml.jackson.databind.ObjectMapper().readValue(rows.get(0),
                new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String,Object>>() {}); }
        catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Invalid snapshot metadata",ex); }
    }

    @Override
    @Transactional
    public int executeRollup(LocalDate snapshotDate, UUID jobRunId) {
        Objects.requireNonNull(snapshotDate, "snapshotDate must not be null");
        UUID effectiveRunId = jobRunId != null ? jobRunId : UUID.randomUUID();

        // Perform rollup across all dim_tenant scopes, pulling vehicles_total from J1 vehicle_daily_snapshot
        // and latestRevision telemetry from rpt.telemetry_daily_snapshot.
        String sql = """
                    WITH
                    scopes AS (
                        SELECT tenant_path AS scope_path
                        FROM rpt.dim_tenant
                    ),
                    fleet_total AS (
                        SELECT s.scope_path,
                               count(v.vehicle_id) AS total_vehicles
                        FROM scopes s
                        LEFT JOIN rpt.vehicle_daily_snapshot v
                               ON v.snapshot_date = CAST(? AS date)
                              AND v.owning_tenant_path <@ s.scope_path
                        GROUP BY s.scope_path
                    ),
                    latest_telemetry AS (
                        SELECT DISTINCT ON (vehicle_id)
                               vehicle_id,
                               owning_tenant_path,
                               soh_pct_last,
                               cell_temp_max_c
                        FROM rpt.telemetry_daily_snapshot
                        WHERE snapshot_date = CAST(? AS date)
                        ORDER BY vehicle_id, revision DESC
                    ),
                    tel_metrics AS (
                        SELECT s.scope_path,
                               count(t.vehicle_id) AS vehicles_reporting,
                               round(avg(t.soh_pct_last)::numeric, 2) AS avg_soh_pct,
                               count(*) FILTER (WHERE t.soh_pct_last < 80.0) AS vehicles_soh_below_80,
                               count(*) FILTER (WHERE t.cell_temp_max_c > 55.0) AS vehicles_temp_alert
                        FROM scopes s
                        LEFT JOIN latest_telemetry t
                               ON t.owning_tenant_path <@ s.scope_path
                        GROUP BY s.scope_path
                    )
                    INSERT INTO rpt.telemetry_daily_rollup (
                        snapshot_date,
                        scope_path,
                        vehicles_total,
                        vehicles_reporting,
                        vehicles_silent,
                        reporting_rate,
                        avg_soh_pct,
                        vehicles_soh_below_80,
                        vehicles_temp_alert,
                        job_run_id,
                        updated_at
                    )
                    SELECT
                        CAST(? AS date) AS snapshot_date,
                        s.scope_path,
                        ft.total_vehicles,
                        tm.vehicles_reporting,
                        (ft.total_vehicles - tm.vehicles_reporting) AS vehicles_silent,
                        CASE WHEN ft.total_vehicles = 0 THEN NULL
                             ELSE round(tm.vehicles_reporting::numeric / ft.total_vehicles::numeric, 4)
                        END AS reporting_rate,
                        tm.avg_soh_pct,
                        tm.vehicles_soh_below_80,
                        tm.vehicles_temp_alert,
                        ? AS job_run_id,
                        now() AS updated_at
                    FROM scopes s
                    JOIN fleet_total ft ON ft.scope_path = s.scope_path
                    JOIN tel_metrics tm ON tm.scope_path = s.scope_path
                    ON CONFLICT (snapshot_date, scope_path)
                    DO UPDATE SET
                        vehicles_total = EXCLUDED.vehicles_total,
                        vehicles_reporting = EXCLUDED.vehicles_reporting,
                        vehicles_silent = EXCLUDED.vehicles_silent,
                        reporting_rate = EXCLUDED.reporting_rate,
                        avg_soh_pct = EXCLUDED.avg_soh_pct,
                        vehicles_soh_below_80 = EXCLUDED.vehicles_soh_below_80,
                        vehicles_temp_alert = EXCLUDED.vehicles_temp_alert,
                        job_run_id = EXCLUDED.job_run_id,
                        updated_at = now()
                    """;

        Date sqlDate = Date.valueOf(snapshotDate);
        return Objects.requireNonNull(transaction.execute(status -> {
            int written = jdbcTemplate.update(sql, sqlDate, sqlDate, sqlDate, effectiveRunId);
            new PostgresDatasetRevisionWriter(jdbcTemplate).bump(BuildTelemetryDailyRollupService.JOB_NAME, snapshotDate);
            return written;
        }));
    }

    @Override
    public List<TelemetryDailyRollup> findByDate(LocalDate date, ScopeFilter filter) {
        String sql = filter.includeDescendants() ? """
                SELECT id, snapshot_date, scope_path::text, vehicles_total, vehicles_reporting,
                    vehicles_silent, reporting_rate, avg_soh_pct, vehicles_soh_below_80, vehicles_temp_alert, job_run_id
                FROM rpt.telemetry_daily_rollup
                WHERE snapshot_date = CAST(:day AS date) AND scope_path <@ CAST(:scope AS ltree)
                ORDER BY scope_path
                """ : """
                WITH latest AS (
                    SELECT DISTINCT ON (vehicle_id) vehicle_id, owning_tenant_path, soh_pct_last, cell_temp_max_c
                    FROM rpt.telemetry_daily_snapshot
                    WHERE snapshot_date = CAST(:day AS date) ORDER BY vehicle_id, revision DESC
                ), fleet AS (
                    SELECT count(*)::int AS total FROM rpt.vehicle_daily_snapshot
                    WHERE snapshot_date = CAST(:day AS date) AND owning_tenant_path = CAST(:scope AS ltree)
                ), metrics AS (
                    SELECT count(*)::int AS reporting, round(avg(soh_pct_last)::numeric, 2) AS soh,
                        count(*) FILTER (WHERE soh_pct_last < 80)::int AS soh_alerts,
                        count(*) FILTER (WHERE cell_temp_max_c > 55)::int AS temp_alerts
                    FROM latest WHERE owning_tenant_path = CAST(:scope AS ltree)
                )
                SELECT r.id, r.snapshot_date, r.scope_path, f.total AS vehicles_total,
                    m.reporting AS vehicles_reporting, f.total - m.reporting AS vehicles_silent,
                    CASE WHEN f.total = 0 THEN NULL ELSE round(m.reporting::numeric / f.total, 4) END AS reporting_rate,
                    m.soh AS avg_soh_pct, m.soh_alerts AS vehicles_soh_below_80,
                    m.temp_alerts AS vehicles_temp_alert, r.job_run_id
                FROM rpt.telemetry_daily_rollup r CROSS JOIN fleet f CROSS JOIN metrics m
                WHERE r.snapshot_date = CAST(:day AS date) AND r.scope_path = CAST(:scope AS ltree)
                """;
        var params = new MapSqlParameterSource()
                .addValue("day", date).addValue("scope", filter.path().toString());
        return ReportQueryTimeout.run(() -> ReportQueryTimeout.jdbc(jdbcTemplate, 5).query(sql, params, ROW_MAPPER));
    }

    @Override
    public List<TelemetryDailyRollup> findByDate(LocalDate date) {
        String sql = """
                SELECT id, snapshot_date, scope_path::text, vehicles_total, vehicles_reporting,
                       vehicles_silent, reporting_rate, avg_soh_pct, vehicles_soh_below_80,
                       vehicles_temp_alert, job_run_id
                FROM rpt.telemetry_daily_rollup
                WHERE snapshot_date = ?
                ORDER BY scope_path
                """;
        return jdbcTemplate.query(sql, ROW_MAPPER, Date.valueOf(date));
    }

    @Override
    public Optional<TelemetryDailyRollup> findByDateAndScopePath(LocalDate date, String scopePath) {
        String sql = """
                SELECT id, snapshot_date, scope_path::text, vehicles_total, vehicles_reporting,
                       vehicles_silent, reporting_rate, avg_soh_pct, vehicles_soh_below_80,
                       vehicles_temp_alert, job_run_id
                FROM rpt.telemetry_daily_rollup
                WHERE snapshot_date = ? AND scope_path = ?::ltree
                """;
        List<TelemetryDailyRollup> results = jdbcTemplate.query(sql, ROW_MAPPER, Date.valueOf(date), scopePath);
        return results.stream().findFirst();
    }

    @Override
    public void save(TelemetryDailyRollup rollup) {
        String sql = """
                INSERT INTO rpt.telemetry_daily_rollup (
                    snapshot_date, scope_path, vehicles_total, vehicles_reporting,
                    vehicles_silent, reporting_rate, avg_soh_pct, vehicles_soh_below_80,
                    vehicles_temp_alert, job_run_id, updated_at
                ) VALUES (?, ?::ltree, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (snapshot_date, scope_path)
                DO UPDATE SET
                    vehicles_total = EXCLUDED.vehicles_total,
                    vehicles_reporting = EXCLUDED.vehicles_reporting,
                    vehicles_silent = EXCLUDED.vehicles_silent,
                    reporting_rate = EXCLUDED.reporting_rate,
                    avg_soh_pct = EXCLUDED.avg_soh_pct,
                    vehicles_soh_below_80 = EXCLUDED.vehicles_soh_below_80,
                    vehicles_temp_alert = EXCLUDED.vehicles_temp_alert,
                    job_run_id = EXCLUDED.job_run_id,
                    updated_at = now()
                """;
        BigDecimal rateVal = rollup.getReportingRate() != null ? rollup.getReportingRate().value() : null;
        transaction.executeWithoutResult(status -> {
            jdbcTemplate.update(sql,
                    Date.valueOf(rollup.getRollupDate()),
                    rollup.getScopePath().toString(),
                    rollup.getVehiclesTotal(),
                    rollup.getVehiclesReporting(),
                    rollup.getVehiclesSilent(),
                    rateVal,
                    rollup.getAvgSohPct(),
                    rollup.getVehiclesSohBelow80(),
                    rollup.getVehiclesTempAlert(),
                    rollup.getJobRunId()
            );
            new PostgresDatasetRevisionWriter(jdbcTemplate).bump(BuildTelemetryDailyRollupService.JOB_NAME, rollup.getRollupDate());
        });
    }
}
