package com.company.report.alerting.adapter.out;

import com.company.report.alerting.application.port.RollupMetricsReader;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** {@link RollupMetricsReader} on rpt.fleet_daily_rollup (J1) and rpt.telemetry_daily_rollup (J2). */
public class PostgresRollupMetricsReader implements RollupMetricsReader {

    // job_name J2 writes for the telemetry rollup; read only, to tell "not built yet" from "row missing".
    private static final String TELEMETRY_ROLLUP_JOB = "telemetry_daily_rollup";

    private final JdbcTemplate jdbc;

    public PostgresRollupMetricsReader(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc must not be null");
    }

    @Override
    public List<ScopeDay> read(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT f.snapshot_date, CAST(f.scope_path AS text), f.total_vehicles, f.unassigned_over_7d,
                       f.removed_1d, t.vehicles_total,
                       EXISTS (SELECT 1 FROM ops.job_run_log l
                               WHERE l.job_name = ? AND l.target_date = f.snapshot_date AND l.status = 'SUCCESS')
                FROM rpt.fleet_daily_rollup f
                LEFT JOIN rpt.telemetry_daily_rollup t
                       ON t.snapshot_date = f.snapshot_date AND t.scope_path = f.scope_path
                WHERE f.snapshot_date BETWEEN ? AND ?
                ORDER BY f.scope_path, f.snapshot_date
                """, (rs, i) -> new ScopeDay(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getInt(3),
                rs.getInt(4), rs.getObject(5, Integer.class), rs.getObject(6, Integer.class), rs.getBoolean(7)),
                TELEMETRY_ROLLUP_JOB, from, to);
    }
}
